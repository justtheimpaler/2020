package app.twentytwenty;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/users")
public class UserManagementController {
    public enum Role { USER, MAINTAINER, ADMIN }
    public record UserDefinition(String username, String password, Role role, List<Long> databaseIds) {}
    public record UserStatus(Boolean enabled) {}
    public record UserSettings(boolean ssoEnabled, boolean automaticPassword) {}
    public record Account(long id, String username, boolean enabled, Role role, List<Long> databaseIds) {}
    public record StatusPeriod(long id, boolean enabled, OffsetDateTime from, OffsetDateTime until,
                               String changedBy, String source) {}
    private record LockedUser(String username, boolean enabled) {}

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final AdministrationAccess access;

    public UserManagementController(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.access = new AdministrationAccess(jdbc);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to manage user" : exception.getReason()));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<?> duplicateKey(DuplicateKeyException exception) {
        boolean duplicateUsername = exception.getMostSpecificCause() instanceof PSQLException postgres
                && postgres.getServerErrorMessage() != null
                && "app_user_username_key".equals(postgres.getServerErrorMessage().getConstraint());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", duplicateUsername
                ? "This username is already in use"
                : "Unable to save user because of a database conflict. Contact an administrator."));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<Account> users(Principal principal) {
        access.requireAdmin(principal);
        return jdbc.query("select id, username, enabled, admin, maintainer from app_user order by username",
                (rs, row) -> new Account(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled"),
                        rs.getBoolean("admin") ? Role.ADMIN : rs.getBoolean("maintainer") ? Role.MAINTAINER : Role.USER,
                        databases(rs.getLong("id"))));
    }

    @GetMapping("/settings")
    @Transactional(readOnly = true)
    public UserSettings settings(Principal principal) {
        access.requireAdmin(principal);
        return userSettings();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Account create(Principal principal, @RequestBody UserDefinition definition) {
        beginChange(principal);
        var settings = userSettings();
        // In SSO mode, creation credentials are assigned on the server, not by the client.
        var validationDefinition = settings.automaticPassword()
                ? new UserDefinition(definition.username(), null, definition.role(), definition.databaseIds()) : definition;
        validate(validationDefinition, settings.ssoEnabled() && !settings.automaticPassword());
        String password = settings.automaticPassword() ? "a" : definition.password();
        if (password == null || password.isEmpty()) password = "a";
        String passwordHash = encoder.encode(password);

        Long id = jdbc.queryForObject("""
                insert into app_user(username, password_hash, admin, maintainer) values (?, ?, ?, ?) returning id
                """, Long.class, definition.username().trim(), passwordHash,
                definition.role() == Role.ADMIN, definition.role() == Role.MAINTAINER);
        if (id == null) throw new IllegalStateException("User ID was not returned");
        saveDatabases(id, definition);
        return account(id);
    }

    @PutMapping("/{userId}")
    @Transactional
    public Account update(Principal principal, @PathVariable long userId, @RequestBody UserDefinition definition) {
        beginChange(principal);
        var target = lockUser(userId);
        validate(definition, false);
        if (target.username().equals(principal.getName()) && definition.role() != Role.ADMIN)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot remove your own administrator role");
        jdbc.update("""
                update app_user set username = ?, admin = ?, maintainer = ? where id = ?
                """, definition.username().trim(), definition.role() == Role.ADMIN, definition.role() == Role.MAINTAINER, userId);
        if (definition.password() != null && !definition.password().isEmpty())
            jdbc.update("update app_user set password_hash = ? where id = ?", encoder.encode(definition.password()), userId);
        saveDatabases(userId, definition);
        return account(userId);
    }

    @PutMapping("/{userId}/enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void status(Principal principal, @PathVariable long userId, @RequestBody UserStatus status) {
        beginChange(principal);
        var target = lockUser(userId);
        if (status.enabled() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An enabled status is required");
        if (!status.enabled() && target.username().equals(principal.getName()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot disable your own account");
        // The database trigger records real transitions only, in this same transaction.
        if (target.enabled() != status.enabled())
            jdbc.update("update app_user set enabled = ? where id = ?", status.enabled(), userId);
    }

    @GetMapping("/{userId}/history")
    @Transactional(readOnly = true)
    public List<StatusPeriod> history(Principal principal, @PathVariable long userId) {
        access.requireAdmin(principal);
        requireUser(userId);
        return jdbc.query("""
                select id, enabled, changed_at,
                  lead(changed_at) over (order by id) as until, changed_by, source
                from user_status_history where user_id = ? order by id
                """, (rs, row) -> new StatusPeriod(rs.getLong("id"), rs.getBoolean("enabled"),
                rs.getObject("changed_at", OffsetDateTime.class), rs.getObject("until", OffsetDateTime.class),
                rs.getString("changed_by"), rs.getString("source")), userId);
    }

    private void beginChange(Principal principal) {
        access.requireAdmin(principal);
        // Serialize administrator changes and recheck after waiting for concurrent revocations.
        jdbc.queryForList("select id from app_user where enabled and admin order by id for update", Long.class);
        access.requireAdmin(principal);
        jdbc.queryForObject("select set_config('app.changed_by', ?, true)", String.class, principal.getName());
    }

    private LockedUser lockUser(long userId) {
        var users = jdbc.query("select username, enabled from app_user where id = ? for update",
                (rs, row) -> new LockedUser(rs.getString("username"), rs.getBoolean("enabled")), userId);
        if (users.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        return users.getFirst();
    }

    private void requireUser(long userId) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from app_user where id = ?)", Boolean.class, userId)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
    }

    private Account account(long userId) {
        return jdbc.queryForObject("select id, username, enabled, admin, maintainer from app_user where id = ?",
                (rs, row) -> new Account(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled"),
                        rs.getBoolean("admin") ? Role.ADMIN : rs.getBoolean("maintainer") ? Role.MAINTAINER : Role.USER,
                        databases(userId)), userId);
    }

    private List<Long> databases(long userId) {
        return jdbc.queryForList("select database_id from maintainer_database where user_id = ? order by database_id", Long.class, userId);
    }

    private void saveDatabases(long userId, UserDefinition definition) {
        jdbc.update("delete from maintainer_database where user_id = ?", userId);
        for (Long databaseId : databaseIds(definition))
            jdbc.update("insert into maintainer_database(user_id, database_id) values (?, ?)", userId, databaseId);
    }

    private List<Long> databaseIds(UserDefinition definition) {
        return definition.databaseIds() == null ? List.of() : definition.databaseIds();
    }

    private UserSettings userSettings() {
        var values = jdbc.queryForList("select value from property where name = ?", String.class, "SSO_ENABLED");
        String value = values.isEmpty() || values.getFirst() == null ? "" : values.getFirst().trim();
        // Missing or invalid values must not opt accounts into a shared creation password.
        return new UserSettings(!"false".equalsIgnoreCase(value), "true".equalsIgnoreCase(value));
    }

    private void validate(UserDefinition definition, boolean requirePassword) {
        var errors = new LinkedHashMap<String, String>();
        if (definition.username() == null || !definition.username().trim().matches("[A-Za-z0-9][A-Za-z0-9._@-]{5,99}"))
            errors.put("username", "Use 6–100 letters, digits, dots, underscores, @ or hyphens, starting with a letter or digit");
        String password = definition.password();
        if (requirePassword || (password != null && !password.isEmpty())) {
            if (password == null || password.isBlank() || password.length() < 6
                    || password.getBytes(StandardCharsets.UTF_8).length > 72)
                errors.put("password", "Use at least 6 characters and at most 72 UTF-8 bytes");
        }
        if (definition.role() == null) errors.put("role", "Select a user type");
        var ids = databaseIds(definition);
        if (ids.size() > 500 || ids.stream().anyMatch(id -> id == null || id <= 0))
            errors.put("databaseIds", "Select valid databases (at most 500)");
        else if (definition.role() != Role.MAINTAINER && !ids.isEmpty())
            errors.put("databaseIds", "Only maintainers need database assignments; administrators can manage every database");
        else for (Long id : new LinkedHashSet<>(ids)) {
            if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from query_database where id = ?)", Boolean.class, id)))
                errors.put("databaseIds", "One or more selected databases no longer exist");
        }
        if (new LinkedHashSet<>(ids).size() != ids.size()) errors.put("databaseIds", "Select each database only once");
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }
}
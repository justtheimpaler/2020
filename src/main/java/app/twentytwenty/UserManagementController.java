package app.twentytwenty;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonValue;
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
    public enum Role {
        ADMIN("ADMIN"), TEAM_MAINTAINER("TEAM MAINTAINER"), QUERY_USER("QUERY USER");

        private final String roleType;

        Role(String roleType) { this.roleType = roleType; }

        @JsonValue
        public String roleType() { return roleType; }

        private static Role fromRoleType(String roleType) {
            for (Role role : values()) if (role.roleType.equals(roleType)) return role;
            throw new IllegalArgumentException("Unknown role type: " + roleType);
        }
    }
    public record UserDefinition(String username, String password) {}
    public record UserStatus(Boolean enabled) {}
    public record UserSettings(boolean ssoEnabled, boolean automaticPassword) {}
    public record Account(long id, String username, boolean enabled, List<Role> roles) {}
    public record TeamUserDefinition(String username) {}
    public record TeamMember(long id, String username, boolean enabled, String roles) {}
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
                && ("user_username_key".equals(postgres.getServerErrorMessage().getConstraint())
                    || "user_uq_team_username".equals(postgres.getServerErrorMessage().getConstraint()));
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", duplicateUsername
                ? "This username is already in use"
                : "Unable to save user because of a database conflict. Contact an administrator."));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<Account> users(Principal principal) {
        access.requireAdmin(principal);
        return jdbc.query("select id, username, enabled from profile order by username",
                (rs, row) -> new Account(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled"),
                        roles(rs.getLong("id"))));
    }

    private long findOrCreateAccountUser(String username, String passwordHash) {
        var inserted = jdbc.query("""
                insert into "user"(username, password_hash) values (?, ?)
                on conflict (username) do nothing returning id
                """, (rs, row) -> rs.getLong("id"), username, passwordHash);
        if (!inserted.isEmpty()) return inserted.getFirst();
        Long id = jdbc.queryForObject("select id from \"user\" where username = ? for update", Long.class, username);
        if (id == null) throw new IllegalStateException("Account user ID was not returned");
        return id;
    }

    private long createAccountUser(String username, String passwordHash) {
        Long id = jdbc.queryForObject("insert into \"user\"(username, password_hash) values (?, ?) returning id",
                Long.class, username, passwordHash);
        if (id == null) throw new IllegalStateException("Account user ID was not returned");
        return id;
    }

    private long createProfile(String username, long accountUserId, Long teamId, Long creatorId, Principal principal) {
        Long id = creatorId == null
                ? jdbc.queryForObject("""
                        insert into profile(username, user_id, team_id, created_by, created_at, enabled)
                        values (?, ?, ?, (select id from profile where username = ? and enabled order by id limit 1), current_timestamp, true)
                        returning id
                        """, Long.class, username, accountUserId, teamId, principal.getName())
                : jdbc.queryForObject("""
                        insert into profile(username, user_id, team_id, created_by, created_at, enabled)
                        values (?, ?, ?, ?, current_timestamp, true) returning id
                        """, Long.class, username, accountUserId, teamId, creatorId);
        if (id == null) throw new IllegalStateException("Profile ID was not returned");
        return id;
    }

    @GetMapping("/team")
    @Transactional(readOnly = true)
    public List<TeamMember> teamUsers(Principal principal, @RequestParam(required = false) Long teamId) {
        long selectedTeamId = requireSelectedTeam(principal, teamId);
        return jdbc.query("""
                select u.id, u.username, u.enabled,
                       string_agg(distinct r.name, ', ' order by r.name) as roles
                from profile u left join \"grant\" g on g.user_id = u.id and g.revoked_at is null
                left join role r on r.id = g.role_id and r.team_id = u.team_id
                where u.team_id = ?
                group by u.id, u.username, u.enabled
                order by u.username, u.id
                """, (rs, row) -> new TeamMember(rs.getLong("id"), rs.getString("username"),
                rs.getBoolean("enabled"), rs.getString("roles")), selectedTeamId);
    }

    @PostMapping("/team")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public TeamMember createTeamUser(Principal principal, @RequestParam(required = false) Long teamId,
                                     @RequestBody TeamUserDefinition definition) {
        boolean admin = access.requireManagement(principal);
        long selectedTeamId = requireSelectedTeam(principal, admin, teamId);
        String username = definition == null || definition.username() == null ? "" : definition.username().trim();
        if (!username.matches("[A-Za-z0-9][A-Za-z0-9._@-]{5,99}"))
            throw new ParameterValidator.InvalidParameters(Map.of("username", "Use 6–100 letters, digits, dots, underscores, @ or hyphens, starting with a letter or digit"));
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from team where id = ? and enabled)",
                Boolean.class, selectedTeamId)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select an enabled team");
        long accountUserId = findOrCreateAccountUser(username, encoder.encode("a"));
        Long creatorId = access.authenticatedAccountId(principal);
        long id = createProfile(username, accountUserId, selectedTeamId, creatorId, principal);
        return jdbc.queryForObject("select id, username, enabled, null::text as roles from profile where id = ?",
                (rs, row) -> new TeamMember(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled"),
                        rs.getString("roles")), id);
    }

    private long requireSelectedTeam(Principal principal, Long requestedTeamId) {
        boolean admin = access.requireManagement(principal);
        return requireSelectedTeam(principal, admin, requestedTeamId);
    }

    private long requireSelectedTeam(Principal principal, boolean admin, Long requestedTeamId) {
        Long selected = admin ? requestedTeamId : access.activeTeamId(principal, false);
        if (selected == null || selected <= 0)
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "Select a team first");
        if (!admin && requestedTeamId != null && !requestedTeamId.equals(selected))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainers can manage users only in the selected team");
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from team where id = ?)", Boolean.class, selected)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found");
        return selected;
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
                ? new UserDefinition(definition.username(), null) : definition;
        validate(validationDefinition, settings.ssoEnabled() && !settings.automaticPassword());
        String password = settings.automaticPassword() ? "a" : definition.password();
        if (password == null || password.isEmpty()) password = "a";
        String passwordHash = encoder.encode(password);

        String username = definition.username().trim();
        long accountUserId = createAccountUser(username, passwordHash);
        long id = createProfile(username, accountUserId, null, access.authenticatedAccountId(principal), principal);
        return account(id);
    }

    @PutMapping("/{userId}")
    @Transactional
    public Account update(Principal principal, @PathVariable long userId, @RequestBody UserDefinition definition) {
        beginChange(principal);
        var target = lockUser(userId);
        validate(definition, false);
        String passwordHash = definition.password() == null || definition.password().isEmpty()
                ? null : encoder.encode(definition.password());
        jdbc.update("""
                update profile set modified_by = (select id from profile where username = ? and enabled order by id limit 1),
                  modified_at = current_timestamp where id = ?
                """, principal.getName(), userId);
        jdbc.update("""
                update "user" set username = ?, password_hash = coalesce(?, password_hash)
                where id = (select user_id from profile where id = ?)
                """, definition.username().trim(), passwordHash, userId);
        if (passwordHash != null)
            jdbc.update("update profile set security_version = security_version + 1 where user_id = (select user_id from profile where id = ?)", userId);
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
            jdbc.update("update profile set enabled = ?, modified_by = (select id from profile where username = ? and enabled order by id limit 1), modified_at = current_timestamp where id = ?",
                    status.enabled(), principal.getName(), userId);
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
        jdbc.queryForList("""
                select u.id from profile u where u.enabled and exists (
                  select 1 from "grant" g join role r on r.id = g.role_id
                  where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null
                ) order by u.id for update
                """, Long.class);
        access.requireAdmin(principal);
        jdbc.queryForObject("select set_config('app.changed_by', ?, true)", String.class, principal.getName());
    }

    private LockedUser lockUser(long userId) {
        var users = jdbc.query("select username, enabled from profile where id = ? for update",
                (rs, row) -> new LockedUser(rs.getString("username"), rs.getBoolean("enabled")), userId);
        if (users.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        return users.getFirst();
    }

    private void requireUser(long userId) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from profile where id = ?)", Boolean.class, userId)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
    }

    private Account account(long userId) {
        return jdbc.queryForObject("select id, username, enabled from profile where id = ?",
                (rs, row) -> new Account(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled"),
                        roles(userId)), userId);
    }

    private List<Role> roles(long userId) {
        return jdbc.query("""
                select distinct r.role_type from "grant" g join role r on r.id = g.role_id
                left join team t on t.id = r.team_id
                where g.user_id = ? and g.revoked_at is null and r.enabled
                  and (r.role_type = 'ADMIN' and r.team_id is null or t.enabled)
                order by r.role_type
                """, (rs, row) -> Role.fromRoleType(rs.getString("role_type")), userId);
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
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }
}
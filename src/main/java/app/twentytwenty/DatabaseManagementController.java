package app.twentytwenty;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/databases")
public class DatabaseManagementController {
    public record Definition(String title, String configCode, String url, String username,
                             @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String password,
                             String driverLocation, String driverClass) {
        @Override public String toString() { return "DatabaseDefinition[" + configCode + "]"; }
    }
    public record Database(long id, String title, String configCode, String url, String username,
                           String driverLocation, String driverClass, boolean enabled) {}
    public record Status(Boolean enabled) {}
    private record Locked(SecondaryDatabases.Definition connection, boolean enabled) {}

    private final JdbcTemplate jdbc;
    private final SecondaryDatabases databases;
    private final JdbcDrivers drivers;
    private final AdministrationAccess access;

    public DatabaseManagementController(JdbcTemplate jdbc, SecondaryDatabases databases, JdbcDrivers drivers) {
        this.jdbc = jdbc;
        this.databases = databases;
        this.drivers = drivers;
        this.access = new AdministrationAccess(jdbc);
    }

    @GetMapping("/drivers")
    public List<String> drivers(Principal principal) {
        access.requireAdmin(principal);
        return drivers.availableLocations();
    }

    @GetMapping
    public List<Database> list(Principal principal) {
        access.requireAdmin(principal);
        // Never select passwords for responses, including responses to administrators.
        return jdbc.query("select id, title, config_code, url, username, driver_location, driver_class, enabled from query_database order by title, id",
                (rs, row) -> new Database(rs.getLong("id"), rs.getString("title"), rs.getString("config_code"),
                        rs.getString("url"), rs.getString("username"), rs.getString("driver_location"),
                        rs.getString("driver_class"), rs.getBoolean("enabled")));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Database create(Principal principal, @RequestBody Definition definition) {
        beginChange(principal);
        validate(definition);
        // New registrations are deliberately disabled. No driver is loaded until enabled.
        Long id = jdbc.queryForObject("""
                insert into query_database(title, config_code, url, username, password, driver_location, driver_class, enabled)
                values (?, ?, ?, ?, ?, ?, ?, false) returning id
                """, Long.class, definition.title().trim(), definition.configCode().trim(), definition.url().trim(),
                definition.username().trim(), definition.password() == null ? "" : definition.password(),
                definition.driverLocation().trim(), definition.driverClass().trim());
        if (id == null) throw new IllegalStateException("Database ID was not returned");
        return response(id, definition, false);
    }

    @PutMapping("/{databaseId}")
    @Transactional
    public Database update(Principal principal, @PathVariable long databaseId, @RequestBody Definition definition) {
        beginChange(principal);
        var existing = lock(databaseId);
        validate(definition);
        if (!existing.connection().code().equals(definition.configCode().trim()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The database code cannot be changed");
        String password = definition.password() == null ? existing.connection().password() : definition.password();
        if (existing.enabled()) prepare(new SecondaryDatabases.Definition(existing.connection().code(),
                definition.url().trim(), definition.username().trim(), password, definition.driverLocation().trim(), definition.driverClass().trim()));
        jdbc.update("""
                update query_database set title = ?, url = ?, username = ?, password = ?, driver_location = ?, driver_class = ? where id = ?
                """, definition.title().trim(), definition.url().trim(), definition.username().trim(), password,
                definition.driverLocation().trim(), definition.driverClass().trim(), databaseId);
        invalidateAfterCommit(existing.connection().code());
        return response(databaseId, definition, existing.enabled());
    }

    @PutMapping("/{databaseId}/enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void status(Principal principal, @PathVariable long databaseId, @RequestBody Status status) {
        beginChange(principal);
        var existing = lock(databaseId);
        if (status.enabled() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An enabled status is required");
        if (status.enabled()) {
            var connection = existing.connection();
            validate(new Definition("Database", connection.code(), connection.url(), connection.username(),
                    connection.password(), connection.driverLocation(), connection.driverClass()));
            prepare(connection);
            checkConnection(connection);
        }
        jdbc.update("update query_database set enabled = ? where id = ?", status.enabled(), databaseId);
        // Preserve saved-query flags, schedules, and all user/maintainer assignments.
        invalidateAfterCommit(existing.connection().code());
    }

    private void beginChange(Principal principal) {
        access.requireAdmin(principal);
        jdbc.queryForList("select id from app_user where username = ? and enabled and admin for update", Long.class, principal.getName());
        access.requireAdmin(principal);
    }

    private Locked lock(long id) {
        var matches = jdbc.query("select * from query_database where id = ? for update", (rs, row) -> new Locked(
                new SecondaryDatabases.Definition(rs.getString("config_code"), rs.getString("url"), rs.getString("username"),
                        rs.getString("password"), rs.getString("driver_location"), rs.getString("driver_class")), rs.getBoolean("enabled")), id);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Database not found");
        return matches.getFirst();
    }

    private void prepare(SecondaryDatabases.Definition definition) {
        try { databases.prepare(definition); }
        catch (ResponseStatusException exception) {
            throw new ParameterValidator.InvalidParameters(Map.of("driverLocation",
                    "Unable to load the JDBC driver for this URL. Check the JAR path relative to lib and the configured driver class."));
        }
    }

    private void checkConnection(SecondaryDatabases.Definition definition) {
        try { databases.checkConnection(definition); }
        catch (SecondaryDatabases.ConnectionFailure exception) {
            throw new ParameterValidator.InvalidParameters(Map.of("url",
                    "Unable to connect using the saved database details. Check the URL, credentials, and network access. "
                    + "Database error: " + exception.databaseMessage()));
        }
    }

    private void invalidateAfterCommit(String code) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { databases.invalidate(code); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { databases.invalidate(code); }
        });
    }

    private Database response(long id, Definition definition, boolean enabled) {
        return new Database(id, definition.title().trim(), definition.configCode().trim(), definition.url().trim(),
                definition.username().trim(), definition.driverLocation().trim(), definition.driverClass().trim(), enabled);
    }

    private void validate(Definition definition) {
        var errors = new LinkedHashMap<String, String>();
        if (definition == null) throw new ParameterValidator.InvalidParameters(Map.of("database", "Database details are required"));
        text(errors, "title", definition.title(), 100);
        text(errors, "username", definition.username(), 200);
        if (definition.configCode() == null || !definition.configCode().trim().matches("[a-z][a-z0-9-]{0,99}"))
            errors.put("configCode", "Use 1–100 lowercase letters, digits or hyphens, starting with a letter");
        if (definition.url() == null || !definition.url().trim().startsWith("jdbc:") || definition.url().length() > 4000
                || definition.url().contains("\n") || definition.url().contains("\r"))
            errors.put("url", "Enter a JDBC URL (at most 4000 characters)");
        String location = definition.driverLocation() == null ? "" : definition.driverLocation().trim();
        if (!JdbcDrivers.validLocation(location))
            errors.put("driverLocation", "Use a .jar path relative to lib, without absolute paths, classpath references, or . / .. segments");
        if (!JdbcDrivers.validClass(definition.driverClass() == null ? null : definition.driverClass().trim()))
            errors.put("driverClass", "Enter the JDBC driver class supplied by the selected JAR (at most 300 characters)");
        if (definition.password() != null && definition.password().length() > 4096)
            errors.put("password", "Maximum length is 4096");
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }

    private void text(Map<String, String> errors, String field, String value, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum)
            errors.put(field, "Enter a value of at most " + maximum + " characters");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to manage database" : exception.getReason()));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<?> duplicateCode(DuplicateKeyException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", "This database code is already in use"));
    }
}
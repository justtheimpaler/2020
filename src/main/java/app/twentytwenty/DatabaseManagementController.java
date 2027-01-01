package app.twentytwenty;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    public record DatabaseColor(long id, String rbg, boolean lightColor, boolean vividColor) {}
    public record Definition(String title, String url, String username,
                             @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String password,
                             Long jdbcDriverId, Long teamId, Long foregroundColorId, Long backgroundColorId, Long accentColorId) {
        @Override public String toString() { return "DatabaseDefinition[" + title + "]"; }
    }
    public record Database(long id, String title, String url, String username, long teamId,
                           long jdbcDriverId, boolean enabled, long foregroundColorId, long backgroundColorId, long accentColorId) {}
    public record Status(Boolean enabled) {}
    private record Locked(SecondaryDatabases.Definition connection, boolean enabled, long teamId, long jdbcDriverId,
                          boolean driverEnabled, long foregroundColorId, long backgroundColorId, long accentColorId) {}

    private final JdbcTemplate jdbc;
    private final SecondaryDatabases databases;
    private final AdministrationAccess access;

    public DatabaseManagementController(JdbcTemplate jdbc, SecondaryDatabases databases) {
        this.jdbc = jdbc;
        this.databases = databases;
        this.access = new AdministrationAccess(jdbc);
    }

    @GetMapping("/drivers")
    public List<JdbcDriverManagementController.JdbcDriver> drivers(Principal principal) {
        boolean admin = access.requireManagement(principal);
        access.activeTeamId(principal, admin);
        return jdbc.query("select id, database_engine, driver_location, driver_class, enabled from jdbc_driver where enabled order by database_engine, id",
                (rs, row) -> new JdbcDriverManagementController.JdbcDriver(rs.getLong("id"), rs.getString("database_engine"),
                        rs.getString("driver_location"), rs.getString("driver_class"), true));
    }

    @GetMapping("/colors")
    public List<DatabaseColor> colors(Principal principal) {
        boolean admin = access.requireManagement(principal);
        access.activeTeamId(principal, admin);
        return jdbc.query("select id, rbg, light_color, vivid_color from color order by id",
                (rs, row) -> new DatabaseColor(rs.getLong("id"), rs.getString("rbg"),
                        rs.getBoolean("light_color"), rs.getBoolean("vivid_color")));
    }

    @GetMapping
    public List<Database> list(Principal principal) {
        boolean admin = access.requireManagement(principal);
        Long activeTeamId = access.activeTeamId(principal, admin);
        // Never select passwords for responses, including responses to administrators.
        return jdbc.query("""
                select d.id, d.title, d.url, d.username, d.team_id, d.jdbc_driver_id, d.enabled,
                       d.foregroung_color_id, d.background_color_id, d.accent_color_id
                from "database" d where ? or exists (
                  select 1 from "profile" u join "grant" g on g.user_id = u.id
                  join role r on r.id = g.role_id join team t on t.id = r.team_id
                  where u.username = ? and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled
                    and g.revoked_at is null and t.enabled and t.id = d.team_id and t.id = ?)
                order by d.title, d.id
                """,
                (rs, row) -> new Database(rs.getLong("id"), rs.getString("title"),
                        rs.getString("url"), rs.getString("username"), rs.getLong("team_id"),
                        rs.getLong("jdbc_driver_id"), rs.getBoolean("enabled"), rs.getLong("foregroung_color_id"),
                        rs.getLong("background_color_id"), rs.getLong("accent_color_id")), admin, principal.getName(), activeTeamId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Database create(Principal principal, @RequestBody Definition definition) {
        boolean admin = beginChange(principal);
        Long teamId = admin ? definition.teamId() : access.activeTeamId(principal, false);
        var scopedDefinition = new Definition(definition.title(), definition.url(), definition.username(),
                definition.password(), definition.jdbcDriverId(), teamId, definition.foregroundColorId(),
                definition.backgroundColorId(), definition.accentColorId());
        var driver = validate(scopedDefinition);
        access.requireTeam(principal, admin, teamId);
        // New registrations are deliberately disabled. No driver is loaded until enabled.
        Long id = jdbc.queryForObject("""
                insert into "database"(team_id, title, url, username, password, jdbc_driver_id,
                  foregroung_color_id, background_color_id, accent_color_id,
                  created_by, created_at, enabled)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, (select id from \"profile\" where username = ? and enabled order by id limit 1), current_timestamp, false) returning id
                """, Long.class, teamId, scopedDefinition.title().trim(), scopedDefinition.url().trim(),
                scopedDefinition.username().trim(), scopedDefinition.password() == null ? "" : scopedDefinition.password(),
                driver.id(), scopedDefinition.foregroundColorId(), scopedDefinition.backgroundColorId(), scopedDefinition.accentColorId(), principal.getName());
        if (id == null) throw new IllegalStateException("Database ID was not returned");
        return response(id, scopedDefinition, teamId, driver.id(), false);
    }

    @PutMapping("/{databaseId}")
    @Transactional
    public Database update(Principal principal, @PathVariable long databaseId, @RequestBody Definition definition) {
        boolean admin = beginChange(principal);
        var existing = lock(databaseId);
        access.requireDatabase(principal, admin, databaseId);
        var savedDefinition = new Definition(definition.title(), definition.url(), definition.username(), definition.password(),
                definition.jdbcDriverId(), definition.teamId(),
                definition.foregroundColorId() == null ? existing.foregroundColorId() : definition.foregroundColorId(),
                definition.backgroundColorId() == null ? existing.backgroundColorId() : definition.backgroundColorId(),
                definition.accentColorId() == null ? existing.accentColorId() : definition.accentColorId());
        var driver = validate(savedDefinition);
        access.requireTeam(principal, admin, definition.teamId());
        if (definition.teamId() != existing.teamId() && Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from "query" where database_id = ?)
                """, Boolean.class, databaseId)))
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Move or remove the database's queries before changing its team");
        String password = definition.password() == null ? existing.connection().password() : definition.password();
        if (existing.enabled()) prepare(new SecondaryDatabases.Definition(existing.connection().databaseId(),
                savedDefinition.url().trim(), savedDefinition.username().trim(), password, driver.driverLocation(), driver.driverClass()));
        jdbc.update("""
                update "database" set team_id = ?, title = ?, url = ?, username = ?, password = ?, jdbc_driver_id = ?,
                  foregroung_color_id = ?, background_color_id = ?, accent_color_id = ?,
                  modified_by = (select id from "profile" where username = ? and enabled order by id limit 1), modified_at = current_timestamp where id = ?
                """, savedDefinition.teamId(), savedDefinition.title().trim(), savedDefinition.url().trim(), savedDefinition.username().trim(), password,
                driver.id(), savedDefinition.foregroundColorId(), savedDefinition.backgroundColorId(), savedDefinition.accentColorId(), principal.getName(), databaseId);
        invalidateAfterCommit(existing.connection().databaseId());
        return response(databaseId, savedDefinition, savedDefinition.teamId(), driver.id(), existing.enabled());
    }

    @PutMapping("/{databaseId}/enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void status(Principal principal, @PathVariable long databaseId, @RequestBody Status status) {
        boolean admin = beginChange(principal);
        var existing = lock(databaseId);
        access.requireDatabase(principal, admin, databaseId);
        if (status.enabled() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An enabled status is required");
        if (status.enabled()) {
            var connection = existing.connection();
            validate(new Definition("Database", connection.url(), connection.username(),
                    connection.password(), existing.jdbcDriverId(), existing.teamId(), existing.foregroundColorId(),
                    existing.backgroundColorId(), existing.accentColorId()));
            if (!existing.driverEnabled())
                throw new ParameterValidator.InvalidParameters(Map.of("jdbcDriverId", "Select an enabled JDBC driver"));
            prepare(connection);
            checkConnection(connection);
        }
        jdbc.update("update \"database\" set enabled = ?, modified_by = (select id from \"profile\" where username = ? and enabled order by id limit 1), modified_at = current_timestamp where id = ?",
                status.enabled(), principal.getName(), databaseId);
        // Preserve saved-query flags, schedules, and all user/maintainer assignments.
        invalidateAfterCommit(existing.connection().databaseId());
    }

    private boolean beginChange(Principal principal) {
        boolean admin = access.requireManagement(principal);
        if (!admin) return false;
        jdbc.queryForList("""
                select u.id from profile u where u.enabled and exists (
                  select 1 from "grant" g join role r on r.id = g.role_id
                  where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null
                ) order by u.id for update
                """, Long.class);
        access.requireAdmin(principal);
        return true;
    }

    private Locked lock(long id) {
        var matches = jdbc.query("""
                select d.id, d.url, d.username, d.password, d.enabled, d.team_id, d.jdbc_driver_id, j.enabled as driver_enabled,
                       j.driver_location, j.driver_class, d.foregroung_color_id, d.background_color_id, d.accent_color_id
                from "database" d join jdbc_driver j on j.id = d.jdbc_driver_id where d.id = ? for update of d, j
                """, (rs, row) -> new Locked(new SecondaryDatabases.Definition(rs.getLong("id"),
                rs.getString("url"), rs.getString("username"), rs.getString("password"),
                rs.getString("driver_location"), rs.getString("driver_class")), rs.getBoolean("enabled"), rs.getLong("team_id"),
                rs.getLong("jdbc_driver_id"), rs.getBoolean("driver_enabled"), rs.getLong("foregroung_color_id"),
                rs.getLong("background_color_id"), rs.getLong("accent_color_id")), id);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Database not found");
        return matches.getFirst();
    }

    private void prepare(SecondaryDatabases.Definition definition) {
        try { databases.prepare(definition); }
        catch (ResponseStatusException exception) {
            throw new ParameterValidator.InvalidParameters(Map.of("jdbcDriverId",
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

    private void invalidateAfterCommit(long databaseId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { databases.invalidate(databaseId); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { databases.invalidate(databaseId); }
        });
    }

    private Database response(long id, Definition definition, long teamId, long jdbcDriverId, boolean enabled) {
        return new Database(id, definition.title().trim(), definition.url().trim(),
                definition.username().trim(), teamId, jdbcDriverId, enabled, definition.foregroundColorId(),
                definition.backgroundColorId(), definition.accentColorId());
    }

    private JdbcDriverManagementController.JdbcDriver validate(Definition definition) {
        var errors = new LinkedHashMap<String, String>();
        if (definition == null) throw new ParameterValidator.InvalidParameters(Map.of("database", "Database details are required"));
        text(errors, "title", definition.title(), 100);
        text(errors, "username", definition.username(), 200);
        color(errors, "foregroundColorId", definition.foregroundColorId());
        color(errors, "backgroundColorId", definition.backgroundColorId());
        color(errors, "accentColorId", definition.accentColorId());
        if (definition.url() == null || !definition.url().trim().startsWith("jdbc:") || definition.url().length() > 4000
                || definition.url().contains("\n") || definition.url().contains("\r"))
            errors.put("url", "Enter a JDBC URL (at most 4000 characters)");
        if (definition.jdbcDriverId() == null || definition.jdbcDriverId() <= 0)
            errors.put("jdbcDriverId", "Select an enabled JDBC driver");
        if (definition.teamId() == null || definition.teamId() <= 0
                || !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from team where id = ?)",
                Boolean.class, definition.teamId())))
            errors.put("teamId", "Select an existing team");
        if (definition.password() != null && definition.password().length() > 4096)
            errors.put("password", "Maximum length is 4096");
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
        var matches = jdbc.query("select id, database_engine, driver_location, driver_class, enabled from jdbc_driver where id = ? for update",
                (rs, row) -> new JdbcDriverManagementController.JdbcDriver(rs.getLong("id"), rs.getString("database_engine"),
                        rs.getString("driver_location"), rs.getString("driver_class"), rs.getBoolean("enabled")), definition.jdbcDriverId());
        if (matches.isEmpty() || !matches.getFirst().enabled())
            throw new ParameterValidator.InvalidParameters(Map.of("jdbcDriverId", "Select an enabled JDBC driver"));
        return matches.getFirst();
    }

    private void text(Map<String, String> errors, String field, String value, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum)
            errors.put(field, "Enter a value of at most " + maximum + " characters");
    }

    private void color(Map<String, String> errors, String field, Long colorId) {
        if (colorId == null || colorId <= 0 || !Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from color where id = ?)", Boolean.class, colorId)))
            errors.put(field, "Select a configured color");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to manage database" : exception.getReason()));
    }

}
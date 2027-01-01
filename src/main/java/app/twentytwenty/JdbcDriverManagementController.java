package app.twentytwenty;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/jdbc-drivers")
public class JdbcDriverManagementController {
    public record Definition(String databaseEngine, String driverLocation, String driverClass) {}
    public record JdbcDriver(long id, String databaseEngine, String driverLocation, String driverClass, boolean enabled) {}
    public record Status(Boolean enabled) {}

    private final JdbcTemplate jdbc;
    private final JdbcDrivers installedDrivers;
    private final AdministrationAccess access;

    public JdbcDriverManagementController(JdbcTemplate jdbc, JdbcDrivers installedDrivers) {
        this.jdbc = jdbc;
        this.installedDrivers = installedDrivers;
        this.access = new AdministrationAccess(jdbc);
    }

    @GetMapping
    public List<JdbcDriver> list(Principal principal) {
        access.requireAdmin(principal);
        return jdbc.query("select id, database_engine, driver_location, driver_class, enabled from jdbc_driver order by database_engine, id",
                (rs, row) -> new JdbcDriver(rs.getLong("id"), rs.getString("database_engine"),
                        rs.getString("driver_location"), rs.getString("driver_class"), rs.getBoolean("enabled")));
    }

    @GetMapping("/enabled")
    public List<JdbcDriver> enabled(Principal principal) {
        access.requireAdmin(principal);
        return jdbc.query("select id, database_engine, driver_location, driver_class, enabled from jdbc_driver where enabled order by database_engine, id",
                (rs, row) -> new JdbcDriver(rs.getLong("id"), rs.getString("database_engine"),
                        rs.getString("driver_location"), rs.getString("driver_class"), true));
    }

    @GetMapping("/locations")
    public List<String> locations(Principal principal) {
        access.requireAdmin(principal);
        return installedDrivers.availableLocations();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public JdbcDriver create(Principal principal, @RequestBody Definition definition) {
        beginChange(principal);
        validate(definition);
        Long id = jdbc.queryForObject("""
                insert into jdbc_driver(database_engine, driver_location, driver_class, created_by, created_at, enabled)
                values (?, ?, ?, (select id from profile where username = ? and enabled order by id limit 1), current_timestamp, false) returning id
                """, Long.class, definition.databaseEngine().trim(), definition.driverLocation().trim(), definition.driverClass().trim(), principal.getName());
        if (id == null) throw new IllegalStateException("JDBC driver ID was not returned");
        return response(id, definition, false);
    }

    @PutMapping("/{driverId}")
    @Transactional
    public JdbcDriver update(Principal principal, @PathVariable long driverId, @RequestBody Definition definition) {
        beginChange(principal);
        JdbcDriver existing = lock(driverId);
        validate(definition);
        if (!jdbc.queryForList("select id from \"database\" where jdbc_driver_id = ? and enabled for update",
                Long.class, driverId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Disable databases using this JDBC driver before changing its properties");
        }
        jdbc.update("update jdbc_driver set database_engine = ?, driver_location = ?, driver_class = ?, modified_by = (select id from profile where username = ? and enabled order by id limit 1), modified_at = current_timestamp where id = ?",
                definition.databaseEngine().trim(), definition.driverLocation().trim(), definition.driverClass().trim(), principal.getName(), driverId);
        return response(driverId, definition, existing.enabled());
    }

    @PutMapping("/{driverId}/enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void status(Principal principal, @PathVariable long driverId, @RequestBody Status status) {
        beginChange(principal);
        JdbcDriver existing = lock(driverId);
        if (status.enabled() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An enabled status is required");
        if (status.enabled()) {
            validate(new Definition(existing.databaseEngine(), existing.driverLocation(), existing.driverClass()));
            if (!installedDrivers.availableLocations().contains(existing.driverLocation()))
                throw new ParameterValidator.InvalidParameters(Map.of("driverLocation", "Install the configured JDBC driver JAR under lib before enabling this driver"));
            try { installedDrivers.validate(existing.driverLocation(), existing.driverClass()); }
            catch (ResponseStatusException exception) {
                throw new ParameterValidator.InvalidParameters(Map.of("driverClass", "The configured class could not be loaded as a JDBC driver from the installed JAR"));
            }
        } else if (!jdbc.queryForList("select id from \"database\" where jdbc_driver_id = ? and enabled for update",
                Long.class, driverId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Disable databases using this JDBC driver before disabling it");
        }
        jdbc.update("update jdbc_driver set enabled = ?, modified_by = (select id from profile where username = ? and enabled order by id limit 1), modified_at = current_timestamp where id = ?",
                status.enabled(), principal.getName(), driverId);
    }

    private void beginChange(Principal principal) {
        access.requireAdmin(principal);
        jdbc.queryForList("""
                select u.id from profile u where u.enabled and exists (
                  select 1 from "grant" g join role r on r.id = g.role_id
                  where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null
                ) order by u.id for update
                """, Long.class);
        access.requireAdmin(principal);
    }

    private JdbcDriver lock(long id) {
        var matches = jdbc.query("select id, database_engine, driver_location, driver_class, enabled from jdbc_driver where id = ? for update",
                (rs, row) -> new JdbcDriver(rs.getLong("id"), rs.getString("database_engine"),
                        rs.getString("driver_location"), rs.getString("driver_class"), rs.getBoolean("enabled")), id);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "JDBC driver not found");
        return matches.getFirst();
    }

    private void validate(Definition definition) {
        var errors = new LinkedHashMap<String, String>();
        if (definition == null) throw new ParameterValidator.InvalidParameters(Map.of("driver", "JDBC driver details are required"));
        if (definition.databaseEngine() == null || definition.databaseEngine().isBlank() || definition.databaseEngine().length() > 200)
            errors.put("databaseEngine", "Enter a database engine of at most 200 characters");
        String location = definition.driverLocation() == null ? "" : definition.driverLocation().trim();
        if (!JdbcDrivers.validLocation(location)) errors.put("driverLocation", "Use a .jar path relative to lib, without absolute paths, classpath references, or . / .. segments");
        if (!JdbcDrivers.validClass(definition.driverClass() == null ? null : definition.driverClass().trim()))
            errors.put("driverClass", "Enter the JDBC driver class supplied by the selected JAR (at most 300 characters)");
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }

    private JdbcDriver response(long id, Definition definition, boolean enabled) {
        return new JdbcDriver(id, definition.databaseEngine().trim(), definition.driverLocation().trim(), definition.driverClass().trim(), enabled);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to manage JDBC driver" : exception.getReason()));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<?> duplicate(DuplicateKeyException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", "This JDBC driver definition is already in use"));
    }
}
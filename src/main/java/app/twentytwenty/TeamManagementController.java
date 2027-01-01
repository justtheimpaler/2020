package app.twentytwenty;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/teams")
public class TeamManagementController {
    public record TeamDefinition(String name, Boolean enabled) {}
    public record Team(long id, String name, boolean enabled, LocalDateTime createdAt, long createdBy,
                       LocalDateTime modifiedAt, Long modifiedBy) {}

    private final JdbcTemplate jdbc;
    private final AdministrationAccess access;

    public TeamManagementController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.access = new AdministrationAccess(jdbc);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to manage teams" : exception.getReason()));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<Team> teams(Principal principal) {
        access.requireAdmin(principal);
        return jdbc.query("select id, name, enabled, created_at, created_by, modified_at, modified_by from team order by name, id",
                (rs, row) -> new Team(rs.getLong("id"), rs.getString("name"), rs.getBoolean("enabled"),
                        rs.getObject("created_at", LocalDateTime.class), rs.getLong("created_by"),
                        rs.getObject("modified_at", LocalDateTime.class), rs.getObject("modified_by", Long.class)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Team create(Principal principal, @RequestBody TeamDefinition definition) {
        long actorId = beginChange(principal);
        validate(definition);
        long id = jdbc.queryForObject("insert into team(name, created_at, created_by, enabled) values (?, current_timestamp, ?, ?) returning id",
                Long.class, definition.name().trim(), actorId, definition.enabled() == null || definition.enabled());
        return team(id);
    }

    @PutMapping("/{teamId}")
    @Transactional
    public Team update(Principal principal, @PathVariable long teamId, @RequestBody TeamDefinition definition) {
        long actorId = beginChange(principal);
        validate(definition);
        boolean wasEnabled = lockTeam(teamId);
        jdbc.update("update team set name = ?, enabled = ?, modified_at = current_timestamp, modified_by = ? where id = ?",
                definition.name().trim(), definition.enabled(), actorId, teamId);
        if (wasEnabled != definition.enabled()) {
            // Refresh sessions when roles become effective or stop being effective.
            jdbc.update("update profile set security_version = security_version + 1 where user_id in " +
                    "(select user_id from profile where id in (select distinct g.user_id from \"grant\" g join role r on r.id = g.role_id " +
                    "where r.team_id = ? and g.revoked_at is null))", teamId);
        }
        return team(teamId);
    }

    private long beginChange(Principal principal) {
        access.requireAdmin(principal);
        jdbc.queryForList("""
                select u.id from profile u where u.enabled and exists (
                  select 1 from "grant" g join role r on r.id = g.role_id
                  where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null
                ) order by u.id for update
                """, Long.class);
        access.requireAdmin(principal);
        return jdbc.queryForObject("select id from profile where username = ? and enabled order by id limit 1", Long.class, principal.getName());
    }

    private void validate(TeamDefinition definition) {
        var errors = new LinkedHashMap<String, String>();
        if (definition == null || definition.name() == null || definition.name().trim().isEmpty())
            errors.put("name", "Enter a team name");
        else if (definition.name().trim().length() > 100) errors.put("name", "Team names must not exceed 100 characters");
        if (definition != null && definition.enabled() == null) errors.put("enabled", "Select whether the team is enabled");
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }

    private boolean lockTeam(long teamId) {
        var states = jdbc.queryForList("select enabled from team where id = ? for update", Boolean.class, teamId);
        if (states.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found");
        return Boolean.TRUE.equals(states.getFirst());
    }

    private Team team(long teamId) {
        return jdbc.queryForObject("select id, name, enabled, created_at, created_by, modified_at, modified_by from team where id = ?",
                (rs, row) -> new Team(rs.getLong("id"), rs.getString("name"), rs.getBoolean("enabled"),
                        rs.getObject("created_at", LocalDateTime.class), rs.getLong("created_by"),
                        rs.getObject("modified_at", LocalDateTime.class), rs.getObject("modified_by", Long.class)), teamId);
    }
}
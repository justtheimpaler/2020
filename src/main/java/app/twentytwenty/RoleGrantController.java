package app.twentytwenty;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonValue;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/grants")
public class RoleGrantController {
    public enum Role {
        ADMIN("ADMIN"), TEAM_MAINTAINER("TEAM MAINTAINER"), QUERY_USER("QUERY_USER");

        private final String roleType;

        Role(String roleType) { this.roleType = roleType; }

        @JsonValue
        public String roleType() { return roleType; }

        public static Role fromRoleType(String roleType) {
            for (Role role : values()) if (role.roleType.equals(roleType)) return role;
            throw new IllegalArgumentException("Unknown role type: " + roleType);
        }
    }
    public record GrantDefinition(Long userId, Long roleId) {}
    public record Grant(long id, long userId, String username, long roleId, String roleName, Role role,
                        Long teamId, String teamName, LocalDateTime grantedAt, LocalDateTime revokedAt) {}
    public record GrantCatalog(List<UserOption> users, List<RoleOption> roles, List<Grant> grants) {}
    public record UserOption(long id, String username, boolean enabled) {}
    public record RoleOption(long id, String name, Role role, Long teamId, String teamName, boolean enabled) {}

    private final JdbcTemplate jdbc;
    private final AdministrationAccess access;

    public RoleGrantController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.access = new AdministrationAccess(jdbc);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> requestError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to manage role grants" : exception.getReason()));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public GrantCatalog catalog(Principal principal) {
        access.requireAdmin(principal);
        var users = jdbc.query("select id, username, enabled from \"user\" order by username",
                (rs, row) -> new UserOption(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled")));
        var roles = jdbc.query("""
                select r.id, r.name, r.role_type, r.team_id, t.name as team_name,
                       r.enabled and coalesce(t.enabled, true) as enabled
                from role r left join team t on t.id = r.team_id order by r.name, r.id
                """, (rs, row) -> new RoleOption(rs.getLong("id"), rs.getString("name"),
                Role.fromRoleType(rs.getString("role_type")), rs.getObject("team_id", Long.class),
                rs.getString("team_name"), rs.getBoolean("enabled")));
        var grants = jdbc.query("""
                select g.id, g.user_id, u.username, r.id as role_id, r.name as role_name, r.role_type,
                       r.team_id, t.name as team_name, g.granted_at, g.revoked_at
                from \"grant\" g join role r on r.id = g.role_id join \"user\" u on u.id = g.user_id
                left join team t on t.id = r.team_id order by g.granted_at desc, g.id desc
                """, (rs, row) -> new Grant(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                rs.getLong("role_id"), rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("team_name"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getObject("revoked_at", LocalDateTime.class)));
        return new GrantCatalog(users, roles, grants);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Grant grant(Principal principal, @RequestBody GrantDefinition definition) {
        beginChange(principal);
        validate(definition);
        requireRoleTarget(definition);
        lockUser(definition.userId());
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from \"grant\" where user_id = ? and role_id = ? and revoked_at is null)
                """, Boolean.class, definition.userId(), definition.roleId())))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This role is already granted to the user");
        Long id = jdbc.queryForObject("""
                insert into \"grant\"(user_id, role_id, granted_at) values (?, ?, current_timestamp) returning id
                """, Long.class, definition.userId(), definition.roleId());
        jdbc.update("update \"user\" set security_version = security_version + 1 where id = ?", definition.userId());
        return grant(id);
    }

    @DeleteMapping("/{grantId}")
    @Transactional
    public Grant revoke(Principal principal, @PathVariable long grantId) {
        beginChange(principal);
        Grant grant = lockGrant(grantId);
        if (grant.revokedAt() != null) return grant;
        if (grant.role() == Role.ADMIN) {
            if (grant.username().equals(principal.getName()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot revoke your own administrator role");
            long activeAdmins = jdbc.queryForObject("""
                    select count(distinct u.id) from \"grant\" g join role r on r.id = g.role_id
                    join \"user\" u on u.id = g.user_id
                    where r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null and u.enabled
                    """, Long.class);
            if (activeAdmins <= 1)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The last enabled administrator role cannot be revoked");
        }
        jdbc.update("update \"grant\" set revoked_at = current_timestamp where id = ? and revoked_at is null", grantId);
        jdbc.update("update \"user\" set security_version = security_version + 1 where id = ?", grant.userId());
        return grant(grantId);
    }

    private long beginChange(Principal principal) {
        access.requireAdmin(principal);
        jdbc.queryForList("""
                select u.id from \"user\" u where u.enabled and exists (
                  select 1 from \"grant\" g join role r on r.id = g.role_id
                  where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null
                ) order by u.id for update
                """, Long.class);
        access.requireAdmin(principal);
        return jdbc.queryForObject("select id from \"user\" where username = ? and enabled", Long.class, principal.getName());
    }

    private void validate(GrantDefinition definition) {
        var errors = new LinkedHashMap<String, String>();
        if (definition == null || definition.userId() == null || definition.userId() <= 0) errors.put("userId", "Select a user");
        if (definition == null || definition.roleId() == null || definition.roleId() <= 0) errors.put("roleId", "Select a role");
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }

    private void lockUser(long userId) {
        var ids = jdbc.queryForList("select id from \"user\" where id = ? for update", Long.class, userId);
        if (ids.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
    }

    private void requireRoleTarget(GrantDefinition definition) {
        if (jdbc.queryForList("""
                select r.id from role r left join team t on t.id = r.team_id
                where r.id = ? and r.enabled and (r.team_id is null or t.enabled) for update of r
                """, Long.class, definition.roleId()).isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select an enabled role for an enabled team");
    }

    private Grant lockGrant(long grantId) {
        var matches = jdbc.query("""
                select g.id, g.user_id, u.username, r.id as role_id, r.name as role_name, r.role_type,
                       r.team_id, t.name as team_name, g.granted_at, g.revoked_at
                from \"grant\" g join role r on r.id = g.role_id join \"user\" u on u.id = g.user_id
                left join team t on t.id = r.team_id
                where g.id = ? for update of g
                """, (rs, row) -> new Grant(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                rs.getLong("role_id"), rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("team_name"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getObject("revoked_at", LocalDateTime.class)), grantId);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Role grant not found");
        return matches.getFirst();
    }

    private Grant grant(long grantId) {
        return jdbc.queryForObject("""
                select g.id, g.user_id, u.username, r.id as role_id, r.name as role_name, r.role_type,
                       r.team_id, t.name as team_name, g.granted_at, g.revoked_at
                from \"grant\" g join role r on r.id = g.role_id join \"user\" u on u.id = g.user_id
                left join team t on t.id = r.team_id where g.id = ?
                """, (rs, row) -> new Grant(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                rs.getLong("role_id"), rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("team_name"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getObject("revoked_at", LocalDateTime.class)), grantId);
    }
}

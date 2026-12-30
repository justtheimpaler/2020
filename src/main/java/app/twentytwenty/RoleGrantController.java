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
        boolean admin = access.requireManagement(principal);
        Long activeTeamId = access.activeTeamId(principal, admin);
        var users = jdbc.query("""
                select distinct u.id, u.username, u.enabled from "user" u
                where ? or exists (
                  select 1 from "grant" ug join role ur on ur.id = ug.role_id
                  join team ut on ut.id = ur.team_id
                  join "user" actor on actor.username = ?
                  join "grant" ag on ag.user_id = actor.id join role ar on ar.id = ag.role_id
                  where ug.user_id = u.id and ug.revoked_at is null and ur.enabled and ur.role_type <> 'ADMIN'
                    and ar.role_type = 'TEAM MAINTAINER' and ar.enabled and ag.revoked_at is null
                    and ut.enabled and ut.id = ur.team_id and ur.team_id = ar.team_id and ar.team_id = ?)
                order by u.username
                """, (rs, row) -> new UserOption(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled")),
                admin, principal.getName(), activeTeamId);
        var roles = jdbc.query("""
                select r.id, r.name, r.role_type, r.team_id, t.name as team_name,
                       r.enabled and coalesce(t.enabled, true) as enabled
                from role r left join team t on t.id = r.team_id
                where ? or (r.role_type <> 'ADMIN' and exists (
                  select 1 from "user" u join "grant" g on g.user_id = u.id
                  join role mr on mr.id = g.role_id join team mt on mt.id = mr.team_id
                  where u.username = ? and u.enabled and mr.role_type = 'TEAM MAINTAINER' and mr.enabled
                    and g.revoked_at is null and mt.enabled and mt.id = r.team_id and mt.id = ?))
                order by r.name, r.id
                """, (rs, row) -> new RoleOption(rs.getLong("id"), rs.getString("name"),
                Role.fromRoleType(rs.getString("role_type")), rs.getObject("team_id", Long.class),
                rs.getString("team_name"), rs.getBoolean("enabled")), admin, principal.getName(), activeTeamId);
        var grants = jdbc.query("""
                select g.id, g.user_id, u.username, r.id as role_id, r.name as role_name, r.role_type,
                       r.team_id, t.name as team_name, g.granted_at, g.revoked_at
                from \"grant\" g join role r on r.id = g.role_id join \"user\" u on u.id = g.user_id
                left join team t on t.id = r.team_id
                where ? or (r.role_type <> 'ADMIN' and exists (
                  select 1 from "user" actor join "grant" mg on mg.user_id = actor.id
                  join role mr on mr.id = mg.role_id join team mt on mt.id = mr.team_id
                  where actor.username = ? and actor.enabled and mr.role_type = 'TEAM MAINTAINER' and mr.enabled
                    and mg.revoked_at is null and mt.enabled and mt.id = r.team_id and mt.id = ?))
                order by g.granted_at desc, g.id desc
                """, (rs, row) -> new Grant(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                rs.getLong("role_id"), rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("team_name"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getObject("revoked_at", LocalDateTime.class)),
                admin, principal.getName(), activeTeamId);
        return new GrantCatalog(users, roles, grants);
    }

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public List<UserOption> findUsers(Principal principal, @RequestParam String username) {
        boolean admin = access.requireManagement(principal);
        access.activeTeamId(principal, admin);
        String normalized = username == null ? "" : username.trim();
        if (!normalized.matches("[A-Za-z0-9][A-Za-z0-9._@-]{5,99}"))
            throw new ParameterValidator.InvalidParameters(Map.of("username", "Enter an exact username (6–100 characters)"));
        return jdbc.query("select id, username, enabled from \"user\" where lower(username) = lower(?) order by username limit 2",
                (rs, row) -> new UserOption(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled")), normalized);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Grant grant(Principal principal, @RequestBody GrantDefinition definition) {
        boolean admin = beginChange(principal);
        validate(definition);
        RoleTarget target = requireRoleTarget(definition);
        if (!admin) {
            if (target.role() == Role.ADMIN || target.teamId() == null)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainers cannot grant global roles");
            access.requireTeam(principal, false, target.teamId());
        }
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
        boolean admin = beginChange(principal);
        Grant grant = lockGrant(grantId);
        if (!admin) {
            if (grant.role() == Role.ADMIN || grant.teamId() == null)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainers cannot revoke global roles");
            access.requireTeam(principal, false, grant.teamId());
        }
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

    private boolean beginChange(Principal principal) {
        boolean admin = access.requireManagement(principal);
        if (!admin) return false;
        jdbc.queryForList("""
                select u.id from \"user\" u where u.enabled and exists (
                  select 1 from \"grant\" g join role r on r.id = g.role_id
                  where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null
                ) order by u.id for update
                """, Long.class);
        access.requireAdmin(principal);
        return true;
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

    private record RoleTarget(Role role, Long teamId) {}

    private RoleTarget requireRoleTarget(GrantDefinition definition) {
        var matches = jdbc.query("""
                select r.role_type, r.team_id from role r left join team t on t.id = r.team_id
                where r.id = ? and r.enabled and (r.team_id is null or t.enabled) for update of r
                """, (rs, row) -> new RoleTarget(Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class)), definition.roleId());
        if (matches.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select an enabled role for an enabled team");
        return matches.getFirst();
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

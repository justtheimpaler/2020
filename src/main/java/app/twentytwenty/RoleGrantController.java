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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/grants")
public class RoleGrantController {
    public enum Role {
        ADMIN("ADMIN"), TEAM_MAINTAINER("TEAM MAINTAINER"), QUERY_USER("QUERY USER");

        private final String roleType;

        Role(String roleType) { this.roleType = roleType; }

        @JsonValue
        public String roleType() { return roleType; }

        public static Role fromRoleType(String roleType) {
            for (Role role : values()) if (role.roleType.equals(roleType)) return role;
            throw new IllegalArgumentException("Unknown role type: " + roleType);
        }
    }
    public record GrantDefinition(Long userId, Long roleId, String username) {}
    public record RoleDefinition(String name, Role role, Long teamId) {}
    public record RoleUpdate(String name, Boolean enabled) {}
    public record Grant(long id, long userId, String username, long roleId, String roleName, Role role,
                        Long teamId, String teamName, long grantedBy, LocalDateTime grantedAt,
                        Long revokedBy, LocalDateTime revokedAt) {}
    public record GrantCatalog(List<UserOption> users, List<RoleOption> roles, List<Grant> grants) {}
    public record TeamGrant(long id, long userId, long roleId, String roleName, Role role,
                            String grantedBy, LocalDateTime grantedAt, String revokedBy, LocalDateTime revokedAt) {}
    public record TeamGrantCatalog(List<UserOption> users, List<RoleOption> roles, List<TeamGrant> grants) {}
    public record UserOption(long id, String username, boolean enabled) {}
    public record RoleOption(long id, String name, Role role, Long teamId, String teamName, boolean enabled,
                             String createdBy, LocalDateTime createdAt, String modifiedBy, LocalDateTime modifiedAt) {}

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final AdministrationAccess access;

    public RoleGrantController(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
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
                select distinct u.id, u.username, u.enabled from profile u
                where ? or exists (
                  select 1 from "grant" ug join role ur on ur.id = ug.role_id
                  join team ut on ut.id = ur.team_id
                  join profile actor on actor.username = ?
                  join "grant" ag on ag.user_id = actor.id join role ar on ar.id = ag.role_id
                  where ug.user_id = u.id and ug.revoked_at is null and ur.enabled and ur.role_type <> 'ADMIN'
                    and ar.role_type = 'TEAM MAINTAINER' and ar.enabled and ag.revoked_at is null
                    and ut.enabled and ut.id = ur.team_id and ur.team_id = ar.team_id and ar.team_id = ?)
                order by u.username
                """, (rs, row) -> new UserOption(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled")),
                admin, principal.getName(), activeTeamId);
        var roles = jdbc.query("""
                select r.id, r.name, r.role_type, r.team_id, t.name as team_name,
                       r.enabled and coalesce(t.enabled, true) as enabled, creator.username as created_by,
                       r.created_at, modifier.username as modified_by, r.modified_at
                from role r left join team t on t.id = r.team_id
                join profile creator on creator.id = r.created_by left join profile modifier on modifier.id = r.modified_by
                where ? or (r.role_type <> 'ADMIN' and exists (
                  select 1 from profile u join "grant" g on g.user_id = u.id
                  join role mr on mr.id = g.role_id join team mt on mt.id = mr.team_id
                  where u.username = ? and u.enabled and mr.role_type = 'TEAM MAINTAINER' and mr.enabled
                    and g.revoked_at is null and mt.enabled and mt.id = r.team_id and mt.id = ?))
                order by r.name, r.id
                """, (rs, row) -> new RoleOption(rs.getLong("id"), rs.getString("name"),
                Role.fromRoleType(rs.getString("role_type")), rs.getObject("team_id", Long.class),
                rs.getString("team_name"), rs.getBoolean("enabled"), rs.getString("created_by"),
                rs.getObject("created_at", LocalDateTime.class), rs.getString("modified_by"),
                rs.getObject("modified_at", LocalDateTime.class)), admin, principal.getName(), activeTeamId);
        var grants = jdbc.query("""
                select g.id, g.user_id, u.username, r.id as role_id, r.name as role_name, r.role_type,
                       r.team_id, t.name as team_name, g.granted_by, g.granted_at, g.revoked_by, g.revoked_at
                from \"grant\" g join role r on r.id = g.role_id join profile u on u.id = g.user_id
                left join team t on t.id = r.team_id
                where ? or (r.role_type <> 'ADMIN' and exists (
                  select 1 from profile actor join "grant" mg on mg.user_id = actor.id
                  join role mr on mr.id = mg.role_id join team mt on mt.id = mr.team_id
                  where actor.username = ? and actor.enabled and mr.role_type = 'TEAM MAINTAINER' and mr.enabled
                    and mg.revoked_at is null and mt.enabled and mt.id = r.team_id and mt.id = ?))
                order by g.granted_at desc, g.id desc
                """, (rs, row) -> new Grant(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                rs.getLong("role_id"), rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("team_name"), rs.getLong("granted_by"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getObject("revoked_by", Long.class),
                rs.getObject("revoked_at", LocalDateTime.class)),
                admin, principal.getName(), activeTeamId);
        return new GrantCatalog(users, roles, grants);
    }

    @GetMapping("/team")
    @Transactional(readOnly = true)
    public TeamGrantCatalog teamCatalog(Principal principal, @RequestParam(required = false) Long teamId) {
        boolean admin = access.requireManagement(principal);
        Long selectedTeamId = admin ? teamId : access.activeTeamId(principal, false);
        if (selectedTeamId == null || selectedTeamId <= 0)
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "Select a team first");
        if (!admin && teamId != null && !teamId.equals(selectedTeamId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainers can manage only their selected team");
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from team where id = ?)",
                Boolean.class, selectedTeamId))) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found");
        var users = jdbc.query("select id, username, enabled from profile where team_id = ? order by username, id",
                (rs, row) -> new UserOption(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled")), selectedTeamId);
        var roles = jdbc.query("""
                select r.id, r.name, r.role_type, r.team_id, t.name as team_name,
                       r.enabled and t.enabled as enabled, creator.username as created_by,
                       r.created_at, modifier.username as modified_by, r.modified_at
                from role r join team t on t.id = r.team_id
                join profile creator on creator.id = r.created_by left join profile modifier on modifier.id = r.modified_by
                where r.team_id = ? order by r.name, r.id
                """, (rs, row) -> new RoleOption(rs.getLong("id"), rs.getString("name"),
                Role.fromRoleType(rs.getString("role_type")), rs.getObject("team_id", Long.class),
                rs.getString("team_name"), rs.getBoolean("enabled"), rs.getString("created_by"),
                rs.getObject("created_at", LocalDateTime.class), rs.getString("modified_by"),
                rs.getObject("modified_at", LocalDateTime.class)), selectedTeamId);
        var grants = jdbc.query("""
                select g.id, g.user_id, g.role_id, r.name as role_name, r.role_type,
                       grantor.username as granted_by, g.granted_at, revoker.username as revoked_by, g.revoked_at
                from \"grant\" g join profile u on u.id = g.user_id join role r on r.id = g.role_id
                join profile grantor on grantor.id = g.granted_by left join profile revoker on revoker.id = g.revoked_by
                where u.team_id = ? and r.team_id = ?
                order by u.username, r.name, g.granted_at desc, g.id desc
                """, (rs, row) -> new TeamGrant(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("role_id"),
                rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")), rs.getString("granted_by"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getString("revoked_by"),
                rs.getObject("revoked_at", LocalDateTime.class)), selectedTeamId, selectedTeamId);
        return new TeamGrantCatalog(users, roles, grants);
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public RoleOption createRole(Principal principal, @RequestBody RoleDefinition definition) {
        boolean admin = beginChange(principal);
        if (definition == null || definition.role() == null)
            throw new ParameterValidator.InvalidParameters(Map.of("role", "Select a role type"));
        String name = definition.name() == null ? "" : definition.name().trim();
        if (name.isEmpty() || name.length() > 100)
            throw new ParameterValidator.InvalidParameters(Map.of("name", "Enter a role name of at most 100 characters"));
        if (!admin && definition.role() != Role.QUERY_USER)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainers can create only QUERY USER roles");
        Long activeTeamId = admin ? null : access.activeTeamId(principal, false);
        if (!admin && definition.teamId() != null && !definition.teamId().equals(activeTeamId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainers can manage roles only in the selected team");
        Long teamId = admin ? definition.teamId() : activeTeamId;
        if (definition.role() == Role.ADMIN) {
            if (!admin || teamId != null)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only administrators can create global roles");
        } else {
            if (teamId == null) throw new ParameterValidator.InvalidParameters(Map.of("teamId", "Select a team"));
            access.requireTeam(principal, admin, teamId);
            if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from team where id = ? and enabled)", Boolean.class, teamId)))
                throw new ParameterValidator.InvalidParameters(Map.of("teamId", "Select an enabled team"));
        }
        Long id = jdbc.queryForObject("""
                insert into role(name, team_id, role_type, created_by, created_at, enabled)
                values (?, ?, ?, (select id from profile where username = ? and enabled order by id limit 1), current_timestamp, true)
                returning id
                """, Long.class, name, teamId, definition.role().roleType(), principal.getName());
        return roleOption(id);
    }

    @PutMapping("/roles/{roleId}")
    @Transactional
    public RoleOption updateRole(Principal principal, @PathVariable long roleId, @RequestBody RoleUpdate update) {
        boolean admin = beginChange(principal);
        if (update == null || update.enabled() == null)
            throw new ParameterValidator.InvalidParameters(Map.of("enabled", "Select whether the role is enabled"));
        var target = lockRole(roleId);
        if (target.role() == Role.ADMIN) {
            if (!admin || target.teamId() != null)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only administrators can manage global roles");
        } else access.requireTeam(principal, admin, target.teamId());
        String name = update.name() == null ? target.name() : update.name().trim();
        if (name.isEmpty() || name.length() > 100)
            throw new ParameterValidator.InvalidParameters(Map.of("name", "Enter a role name of at most 100 characters"));
        if (target.enabled() != update.enabled())
            jdbc.update("""
                    update role set name = ?, enabled = ?, modified_by = (select id from profile where username = ? and enabled order by id limit 1),
                      modified_at = current_timestamp where id = ?
                    """, name, update.enabled(), principal.getName(), roleId);
        else if (!target.name().equals(name))
            jdbc.update("""
                    update role set name = ?, modified_by = (select id from profile where username = ? and enabled order by id limit 1),
                      modified_at = current_timestamp where id = ?
                    """, name, principal.getName(), roleId);
        if (target.enabled() != update.enabled()) jdbc.update("""
                update profile set security_version = security_version + 1 where user_id in
                (select user_id from profile where id in
                  (select user_id from \"grant\" where role_id = ? and revoked_at is null))
                """, roleId);
        return roleOption(roleId);
    }

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public List<UserOption> findUsers(Principal principal, @RequestParam String username) {
        access.requireAdmin(principal);
        String normalized = username == null ? "" : username.trim();
        if (!normalized.matches("[A-Za-z0-9][A-Za-z0-9._@-]{5,99}"))
            throw new ParameterValidator.InvalidParameters(Map.of("username", "Enter an exact username (6–100 characters)"));
        return jdbc.query("select id, username, enabled from profile where lower(username) = lower(?) order by username limit 2",
                (rs, row) -> new UserOption(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled")), normalized);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Grant grant(Principal principal, @RequestBody GrantDefinition definition) {
        boolean admin = beginChange(principal);
        validate(definition, admin);
        RoleTarget target = requireRoleTarget(definition);
        if (!admin) {
            if (target.role() == Role.ADMIN || target.teamId() == null)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainers cannot grant global roles");
            access.requireTeam(principal, false, target.teamId());
        }
        long userId = definition.userId() != null ? definition.userId()
                : findOrCreateUser(definition.username(), principal);
        lockUser(userId);
        Long userTeamId = jdbc.queryForObject("select team_id from profile where id = ?", Long.class, userId);
        if (!java.util.Objects.equals(userTeamId, target.teamId()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected user and role must belong to the same team");
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from \"grant\" where user_id = ? and role_id = ? and revoked_at is null)
                """, Boolean.class, userId, definition.roleId()))) {
            if (!admin) {
                Long existingGrant = jdbc.queryForObject("""
                        select id from \"grant\" where user_id = ? and role_id = ? and revoked_at is null
                        order by id desc limit 1
                        """, Long.class, userId, definition.roleId());
                return grant(existingGrant);
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This role is already granted to the user");
        }
        Long actorId = access.authenticatedAccountId(principal);
        Long id = actorId == null
                ? jdbc.queryForObject("""
                        insert into \"grant\"(user_id, role_id, granted_by, granted_at)
                        values (?, ?, (select id from profile where username = ? and enabled order by id limit 1), current_timestamp) returning id
                        """, Long.class, userId, definition.roleId(), principal.getName())
                : jdbc.queryForObject("insert into \"grant\"(user_id, role_id, granted_by, granted_at) values (?, ?, ?, current_timestamp) returning id",
                        Long.class, userId, definition.roleId(), actorId);
        jdbc.update("update profile set security_version = security_version + 1 where user_id = (select user_id from profile where id = ?)", userId);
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
                    join profile u on u.id = g.user_id
                    where r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null and u.enabled
                    """, Long.class);
            if (activeAdmins <= 1)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The last enabled administrator role cannot be revoked");
        }
        Long actorId = access.authenticatedAccountId(principal);
        if (actorId == null)
            jdbc.update("update \"grant\" set revoked_by = (select id from profile where username = ? and enabled order by id limit 1), revoked_at = current_timestamp where id = ? and revoked_at is null",
                    principal.getName(), grantId);
        else jdbc.update("update \"grant\" set revoked_by = ?, revoked_at = current_timestamp where id = ? and revoked_at is null",
                actorId, grantId);
        jdbc.update("update profile set security_version = security_version + 1 where user_id = (select user_id from profile where id = ?)", grant.userId());
        return grant(grantId);
    }

    private boolean beginChange(Principal principal) {
        boolean admin = access.requireManagement(principal);
        if (!admin) return false;
        jdbc.queryForList("""
                select u.id from profile u where u.enabled and exists (
                  select 1 from \"grant\" g join role r on r.id = g.role_id
                  where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null
                ) order by u.id for update
                """, Long.class);
        access.requireAdmin(principal);
        return true;
    }

    private void validate(GrantDefinition definition, boolean admin) {
        var errors = new LinkedHashMap<String, String>();
        if (definition == null || (admin && (definition.userId() == null || definition.userId() <= 0))
                || (!admin && definition.userId() != null && definition.userId() <= 0))
            errors.put("userId", "Select a user");
        if (!admin && (definition == null || (definition.userId() == null && (definition.username() == null
                || !definition.username().trim().matches("[A-Za-z0-9][A-Za-z0-9._@-]{5,99}")))))
            errors.put("username", "Enter a username (6–100 characters)");
        if (definition == null || definition.roleId() == null || definition.roleId() <= 0) errors.put("roleId", "Select a role");
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }

    private long findOrCreateUser(String requestedUsername, Principal principal) {
        String username = requestedUsername.trim();
        Long activeTeamId = access.activeTeamId(principal, false);
        var matches = jdbc.query("""
                select id from profile where team_id = ? and lower(username) = lower(?) order by id limit 1 for update
                """, (rs, row) -> rs.getLong("id"), activeTeamId, username);
        if (!matches.isEmpty()) return matches.getFirst();
        var accountUsers = jdbc.query("""
                insert into "user"(username, password_hash) values (?, ?)
                on conflict (username) do nothing returning id
                """, (rs, row) -> rs.getLong("id"), username, encoder.encode("a"));
        Long accountUserId = accountUsers.isEmpty()
                ? jdbc.queryForObject("select id from \"user\" where username = ? for update", Long.class, username)
                : accountUsers.getFirst();
        var created = jdbc.query("""
                insert into profile(username, user_id, team_id, created_by, created_at, enabled)
                values (?, ?, ?, (select id from profile where username = ? and enabled order by id limit 1), current_timestamp, true)
                on conflict (team_id, username) do nothing returning id
                """, (rs, row) -> rs.getLong("id"), username, accountUserId, activeTeamId, principal.getName());
        if (!created.isEmpty()) return created.getFirst();
        var concurrent = jdbc.query("select id from profile where team_id = ? and lower(username) = lower(?) order by id limit 1 for update",
                (rs, row) -> rs.getLong("id"), activeTeamId, username);
        if (concurrent.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Unable to create the account");
        return concurrent.getFirst();
    }

    private record LockedRole(Role role, Long teamId, String name, boolean enabled) {}

    private LockedRole lockRole(long roleId) {
        var matches = jdbc.query("""
                select r.role_type, r.team_id, r.name, r.enabled and coalesce(t.enabled, true) as enabled
                from role r left join team t on t.id = r.team_id where r.id = ? for update of r
                """, (rs, row) -> new LockedRole(Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("name"), rs.getBoolean("enabled")), roleId);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Role not found");
        return matches.getFirst();
    }

    private RoleOption roleOption(long roleId) {
        return jdbc.queryForObject("""
                select r.id, r.name, r.role_type, r.team_id, t.name as team_name,
                       r.enabled and coalesce(t.enabled, true) as enabled, creator.username as created_by,
                       r.created_at, modifier.username as modified_by, r.modified_at
                from role r left join team t on t.id = r.team_id
                join profile creator on creator.id = r.created_by left join profile modifier on modifier.id = r.modified_by
                where r.id = ?
                """, (rs, row) -> new RoleOption(rs.getLong("id"), rs.getString("name"),
                Role.fromRoleType(rs.getString("role_type")), rs.getObject("team_id", Long.class),
                rs.getString("team_name"), rs.getBoolean("enabled"), rs.getString("created_by"),
                rs.getObject("created_at", LocalDateTime.class), rs.getString("modified_by"),
                rs.getObject("modified_at", LocalDateTime.class)), roleId);
    }

    private void lockUser(long userId) {
        var ids = jdbc.queryForList("select id from profile where id = ? for update", Long.class, userId);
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
                       r.team_id, t.name as team_name, g.granted_by, g.granted_at, g.revoked_by, g.revoked_at
                from \"grant\" g join role r on r.id = g.role_id join profile u on u.id = g.user_id
                left join team t on t.id = r.team_id
                where g.id = ? for update of g
                """, (rs, row) -> new Grant(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                rs.getLong("role_id"), rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("team_name"), rs.getLong("granted_by"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getObject("revoked_by", Long.class),
                rs.getObject("revoked_at", LocalDateTime.class)), grantId);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Role grant not found");
        return matches.getFirst();
    }

    private Grant grant(long grantId) {
        return jdbc.queryForObject("""
                select g.id, g.user_id, u.username, r.id as role_id, r.name as role_name, r.role_type,
                       r.team_id, t.name as team_name, g.granted_by, g.granted_at, g.revoked_by, g.revoked_at
                from \"grant\" g join role r on r.id = g.role_id join profile u on u.id = g.user_id
                left join team t on t.id = r.team_id where g.id = ?
                """, (rs, row) -> new Grant(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                rs.getLong("role_id"), rs.getString("role_name"), Role.fromRoleType(rs.getString("role_type")),
                rs.getObject("team_id", Long.class), rs.getString("team_name"), rs.getLong("granted_by"),
                rs.getObject("granted_at", LocalDateTime.class), rs.getObject("revoked_by", Long.class),
                rs.getObject("revoked_at", LocalDateTime.class)), grantId);
    }
}

package app.twentytwenty;

import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

final class AdministrationAccess {
    private final JdbcTemplate jdbc;

    AdministrationAccess(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    boolean isAdmin(Principal principal) {
        return principal != null && Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from "user" u join "grant" g on g.user_id = u.id join role r on r.id = g.role_id
                  where u.username = ? and u.enabled and r.role_type = 'ADMIN' and r.team_id is null
                    and r.enabled and g.revoked_at is null)
                """, Boolean.class, principal.getName()));
    }

    void requireAdmin(Principal principal) {
        if (!isAdmin(principal))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access required");
    }

    boolean requireManagement(Principal principal) {
        if (isAdmin(principal)) return true;
        if (principal == null || !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from "user" u join "grant" g on g.user_id = u.id join role r on r.id = g.role_id
                  join team t on t.id = r.team_id
                  where u.username = ? and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled
                    and g.revoked_at is null and t.enabled)
                """, Boolean.class, principal.getName())))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator or maintainer access required");
        return false;
    }

    void requireDatabase(Principal principal, boolean admin, long databaseId) {
        if (!admin && !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from "database" d join team t on t.id = d.team_id
                join role r on r.team_id = t.id join "grant" g on g.role_id = r.id join "user" u on u.id = g.user_id
                where u.username = ? and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled and g.revoked_at is null
                  and t.enabled and d.id = ?)
                """, Boolean.class, principal.getName(), databaseId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Database is not assigned to this maintainer");
    }

    void requireQuery(Principal principal, boolean admin, long queryId) {
        if (!admin && !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from "query" q join "database" d on d.id = q.database_id and d.team_id = q.team_id
                join team t on t.id = d.team_id join role r on r.team_id = t.id
                join "grant" g on g.role_id = r.id join "user" u on u.id = g.user_id
                where u.username = ? and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled
                  and g.revoked_at is null and t.enabled and q.id = ?)
                """, Boolean.class, principal.getName(), queryId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Query is outside this maintainer's assigned databases");
    }
}
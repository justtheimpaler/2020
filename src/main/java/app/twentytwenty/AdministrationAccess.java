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
                select exists(select 1 from app_user where username = ? and enabled and admin)
                """, Boolean.class, principal.getName()));
    }

    void requireAdmin(Principal principal) {
        if (!isAdmin(principal))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access required");
    }

    boolean requireManagement(Principal principal) {
        if (isAdmin(principal)) return true;
        if (principal == null || !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from app_user where username = ? and enabled and maintainer)
                """, Boolean.class, principal.getName())))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator or maintainer access required");
        return false;
    }

    void requireDatabase(Principal principal, boolean admin, long databaseId) {
        if (!admin && !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from maintainer_database m join app_user u on u.id = m.user_id
                where u.username = ? and u.enabled and u.maintainer and m.database_id = ?)
                """, Boolean.class, principal.getName(), databaseId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Database is not assigned to this maintainer");
    }

    void requireQuery(Principal principal, boolean admin, long queryId) {
        if (!admin && !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from saved_query q join maintainer_database m on m.database_id = q.database_id
                join app_user u on u.id = m.user_id
                where u.username = ? and u.enabled and u.maintainer and q.id = ?)
                """, Boolean.class, principal.getName(), queryId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Query is outside this maintainer's assigned databases");
    }
}
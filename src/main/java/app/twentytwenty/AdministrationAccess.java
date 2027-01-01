package app.twentytwenty;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

final class AdministrationAccess {
    private final JdbcTemplate jdbc;

    AdministrationAccess(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    boolean isAdmin(Principal principal) {
        if (principal == null) return false;
        Long accountId = accountId(principal);
        String identity = accountId == null ? "u.username = ?" : "u.user_id = ?";
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from profile u join \"grant\" g on g.user_id = u.id join role r on r.id = g.role_id "
                + "where " + identity + " and u.enabled and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null)",
                Boolean.class, accountId == null ? principal.getName() : accountId));
    }

    void requireAdmin(Principal principal) {
        if (!isAdmin(principal))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access required");
    }

    boolean requireManagement(Principal principal) {
        if (isAdmin(principal)) return true;
        if (principal == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator or maintainer access required");
        Long accountId = accountId(principal);
        String identity = accountId == null ? "u.username = ?" : "u.user_id = ?";
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from profile u join \"grant\" g on g.user_id = u.id join role r on r.id = g.role_id "
                + "join team t on t.id = r.team_id where " + identity
                + " and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled and g.revoked_at is null and t.enabled)",
                Boolean.class, accountId == null ? principal.getName() : accountId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator or maintainer access required");
        return false;
    }

    void requireDatabase(Principal principal, boolean admin, long databaseId) {
        if (admin) return;
        long teamId = activeTeamId(principal);
        Long accountId = accountId(principal);
        String identity = accountId == null ? "u.username = ?" : "u.user_id = ?";
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from \"database\" d join team t on t.id = d.team_id "
                + "join role r on r.team_id = t.id join \"grant\" g on g.role_id = r.id join profile u on u.id = g.user_id where "
                + identity + " and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled and g.revoked_at is null "
                + "and t.enabled and d.id = ? and d.team_id = ?)", Boolean.class,
                accountId == null ? principal.getName() : accountId, databaseId, teamId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Database is not assigned to this maintainer");
    }

    void requireTeam(Principal principal, boolean admin, long teamId) {
        if (admin) return;
        long activeTeamId = activeTeamId(principal);
        if (teamId != activeTeamId || !assignedToTeam(principal, teamId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Team is not the selected team assigned to this maintainer");
    }

    Long activeTeamId(Principal principal, boolean admin) {
        if (admin) return null;
        return activeTeamId(principal);
    }

    private long activeTeamId(Principal principal) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Maintainer access required");
        HttpServletRequest request = currentRequest();
        String header = request == null ? null : request.getHeader("X-Active-Team");
        if (header == null || header.isBlank())
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "Select one of your maintained teams first");
        long teamId;
        try { teamId = Long.parseLong(header); }
        catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid active team selection");
        }
        if (teamId <= 0 || !assignedToTeam(principal, teamId))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Selected team is not assigned to this maintainer");
        return teamId;
    }

    private boolean assignedToTeam(Principal principal, long teamId) {
        Long accountId = accountId(principal);
        String identity = accountId == null ? "u.username = ?" : "u.user_id = ?";
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from profile u join \"grant\" g on g.user_id = u.id "
                + "join role r on r.id = g.role_id join team t on t.id = r.team_id where " + identity
                + " and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled and g.revoked_at is null and t.enabled and t.id = ?)",
                Boolean.class, accountId == null ? principal.getName() : accountId, teamId));
    }

    private Long accountId(Principal principal) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof SecurityConfiguration.AccountUser user
                && user.getUsername().equals(principal.getName())) return user.accountUserId;
        return null;
    }

    Long authenticatedAccountId(Principal principal) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof SecurityConfiguration.AccountUser user
                && principal != null && user.getUsername().equals(principal.getName())) return user.id;
        return null;
    }

    private HttpServletRequest currentRequest() {
        var attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servletAttributes ? servletAttributes.getRequest() : null;
    }

    void requireQuery(Principal principal, boolean admin, long queryId) {
        if (admin) return;
        long teamId = activeTeamId(principal);
        Long accountId = accountId(principal);
        String identity = accountId == null ? "u.username = ?" : "u.user_id = ?";
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from \"query\" q join \"database\" d on d.id = q.database_id and d.team_id = q.team_id "
                + "join team t on t.id = d.team_id join role r on r.team_id = t.id "
                + "join \"grant\" g on g.role_id = r.id join profile u on u.id = g.user_id where " + identity
                + " and u.enabled and r.role_type = 'TEAM MAINTAINER' and r.enabled and g.revoked_at is null "
                + "and t.enabled and q.id = ? and q.team_id = ?)", Boolean.class,
                accountId == null ? principal.getName() : accountId, queryId, teamId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Query is outside this maintainer's assigned databases");
    }
}
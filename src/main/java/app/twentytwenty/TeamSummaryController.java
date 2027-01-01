package app.twentytwenty;

import java.security.Principal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/maintainer/summary")
public class TeamSummaryController {
    public record DatabaseSummary(long id, String title, boolean enabled) {}
    public record UserSummary(long id, String username, boolean enabled, String roles) {}
    public record QuerySummary(long id, String title, String databaseTitle, boolean enabled, boolean scheduled,
                               long runsLast7Days, long runsLast30Days, long runsAllTime) {}
    public record TeamSummary(long id, String name, boolean enabled, List<DatabaseSummary> databases,
                              List<UserSummary> users, List<QuerySummary> queries) {}
    public record TeamOption(long id, String name, boolean enabled) {}

    private final JdbcTemplate jdbc;
    private final AdministrationAccess access;

    public TeamSummaryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.access = new AdministrationAccess(jdbc);
    }

    @GetMapping("/teams")
    @Transactional(readOnly = true)
    public List<TeamOption> teams(Principal principal) {
        boolean admin = access.requireManagement(principal);
        if (admin) return jdbc.query("select id, name, enabled from team order by name, id",
                (rs, row) -> new TeamOption(rs.getLong("id"), rs.getString("name"), rs.getBoolean("enabled")));
        return jdbc.query("""
                select distinct t.id, t.name, t.enabled from team t
                join role r on r.team_id = t.id and r.role_type = 'TEAM MAINTAINER' and r.enabled
                join "grant" g on g.role_id = r.id and g.revoked_at is null
                join profile u on u.id = g.user_id and u.enabled
                where u.username = ? and t.enabled order by t.name, t.id
                """, (rs, row) -> new TeamOption(rs.getLong("id"), rs.getString("name"), rs.getBoolean("enabled")),
                principal.getName());
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<TeamSummary> summary(Principal principal) {
        boolean admin = access.requireManagement(principal);
        Long activeTeamId = access.activeTeamId(principal, admin);
        var teams = jdbc.query(admin
                        ? "select id, name, enabled from team order by name, id"
                        : "select id, name, enabled from team where id = ? and enabled order by name, id",
                (rs, row) -> new TeamSummary(rs.getLong("id"), rs.getString("name"), rs.getBoolean("enabled"),
                        List.of(), List.of(), List.of()), admin ? new Object[0] : new Object[] {activeTeamId});
        return teams.stream().map(team -> new TeamSummary(team.id(), team.name(), team.enabled(),
                databases(team.id()), users(team.id()), queries(team.id()))).toList();
    }

    private List<DatabaseSummary> databases(long teamId) {
        return jdbc.query("select id, title, enabled from \"database\" where team_id = ? order by title, id",
                (rs, row) -> new DatabaseSummary(rs.getLong("id"), rs.getString("title"), rs.getBoolean("enabled")), teamId);
    }

    private List<UserSummary> users(long teamId) {
        return jdbc.query("""
                select u.id, u.username, u.enabled,
                       string_agg(distinct r.role_type, ', ' order by r.role_type) as roles
                from "grant" g
                join role r on r.id = g.role_id
                join profile u on u.id = g.user_id
                where r.team_id = ? and r.role_type in ('TEAM MAINTAINER', 'QUERY USER') and g.revoked_at is null
                group by u.id, u.username, u.enabled
                order by u.username, u.id
                """, (rs, row) -> new UserSummary(rs.getLong("id"), rs.getString("username"), rs.getBoolean("enabled"),
                rs.getString("roles")), teamId);
    }

    private List<QuerySummary> queries(long teamId) {
        return jdbc.query("""
                select q.id, q.title, d.title as database_title, q.enabled, q.scheduled,
                       count(l.id) filter (where l.started_at >= current_timestamp - interval '7 days') as runs_last_7_days,
                       count(l.id) filter (where l.started_at >= current_timestamp - interval '30 days') as runs_last_30_days,
                       count(l.id) as runs_all_time
                from "query" q
                join "database" d on d.id = q.database_id and d.team_id = q.team_id
                left join public.query_execution_log l on l.query_id = q.id
                where q.team_id = ?
                group by q.id, q.title, d.title, q.enabled, q.scheduled
                order by runs_last_7_days desc, q.title, q.id
                """, (rs, row) -> new QuerySummary(rs.getLong("id"), rs.getString("title"),
                rs.getString("database_title"), rs.getBoolean("enabled"), rs.getBoolean("scheduled"),
                rs.getLong("runs_last_7_days"), rs.getLong("runs_last_30_days"), rs.getLong("runs_all_time")), teamId);
    }
}
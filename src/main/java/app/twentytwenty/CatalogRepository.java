package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class CatalogRepository {
    private final JdbcTemplate jdbc;
    private static final String BASE_SELECT = """
            select q.*, c.rbg as query_color, d.title as database_title,
                   database_foreground.rbg as database_foreground_color,
                   database_background.rbg as database_background_color, database_accent.rbg as database_accent_color
            from "query" q join "database" d on d.id = q.database_id and d.team_id = q.team_id
            join color c on c.id = q.color_id
            join color database_foreground on database_foreground.id = d.foregroung_color_id
            join color database_background on database_background.id = d.background_color_id
            join color database_accent on database_accent.id = d.accent_color_id
            """;
    private static final String SELECT = BASE_SELECT + """
            join access a on a.query_id = q.id and a.team_id = q.team_id and a.removed_at is null
            join role r on r.id = a.role_id and r.team_id = a.team_id and r.role_type = a.role_type
            join "grant" g on g.role_id = r.id
            join profile p on p.id = g.user_id
            join team t on t.id = r.team_id
            where p.username = ? and p.enabled and r.role_type = 'QUERY USER' and r.enabled and g.revoked_at is null
              and t.enabled and q.enabled and d.enabled
            """;
    private static final String SCHEDULED_SELECT = BASE_SELECT + """
            where q.enabled and d.enabled and q.scheduled
              and nullif(trim(q.email_to), '') is not null
              and (q.schedule_options is not null or nullif(trim(q.cron_schedule), '') is not null)
              and not exists (select 1 from parameter p where p.query_id = q.id)
            """;
    private final RowMapper<SavedQuery> mapper = (rs, row) -> new SavedQuery(
            rs.getLong("id"), rs.getLong("database_id"), rs.getString("database_title"),
            rs.getString("title"), rs.getString("description"),
            rs.getString("sql_text"), Actions.forSchedule(rs.getBoolean("scheduled")),
            rs.getBoolean("scheduled"), rs.getString("cron_schedule"), rs.getInt("preview_limit"), rs.getString("email_to"),
            rs.getString("email_subject"), List.of(), QuerySchedule.fromJson(rs.getString("schedule_options")),
             AttachmentType.valueOf(rs.getString("attachment_type")), rs.getString("email_cc"), rs.getString("email_body"),
            rs.getString("query_color"));

    public CatalogRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private record CatalogEntry(SavedQuery query, String foregroundColor, String backgroundColor, String accentColor) {}

    public List<DatabaseGroup> groups(String username) {
        return groups(username, null);
    }

    public List<DatabaseGroup> groups(String username, Long teamId) {
        String scope = teamId == null ? "" : " and q.team_id = ?";
        var entries = jdbc.query(SELECT + scope + " order by d.title, q.title", (rs, row) -> new CatalogEntry(
                mapper.mapRow(rs, row), rs.getString("database_foreground_color"),
                rs.getString("database_background_color"), rs.getString("database_accent_color")),
                teamId == null ? new Object[] {username} : new Object[] {username, teamId});
        var groups = new LinkedHashMap<Long, DatabaseGroup>();
        for (var entry : entries) {
            var query = entry.query();
            groups.computeIfAbsent(query.databaseId(), id -> new DatabaseGroup(
                    id, query.databaseTitle(), new ArrayList<>(), entry.foregroundColor(),
                    entry.backgroundColor(), entry.accentColor())).queries().add(withParameters(query).card());
        }
        return List.copyOf(groups.values());
    }

    public SavedQuery authorized(String username, long id) {
        return authorized(username, id, null);
    }

    public SavedQuery authorized(String username, long id, Long teamId) {
        String scope = teamId == null ? "" : " and q.team_id = ?";
        Object[] arguments = teamId == null ? new Object[] {username, id} : new Object[] {username, teamId, id};
        var queries = jdbc.query(SELECT + scope + " and q.id = ?", mapper, arguments);
        if (queries.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Query not found or not accessible");
        }
        return withParameters(queries.getFirst());
    }

    public List<SavedQuery> scheduledQueries() {
        return jdbc.query(SCHEDULED_SELECT + " order by q.id", mapper);
    }

    public Optional<SavedQuery> scheduledQuery(long id) {
        return jdbc.query(SCHEDULED_SELECT + " and q.id = ?", mapper, id).stream().findFirst();
    }

    private SavedQuery withParameters(SavedQuery query) {
        if (query.scheduled()) return query;
        var parameters = jdbc.query("""
                select * from parameter
                where query_id = ? and query_scheduled = false order by position, id
                """, (rs, row) -> {
                    var type = ParameterType.fromDatabase(rs.getString("type"));
                    var minimum = rs.getBigDecimal("minimum");
                    var maximum = rs.getBigDecimal("maximum");
                    if (type == ParameterType.YEAR) {
                        minimum = minimum == null ? DEFAULT_YEAR_MINIMUM : minimum;
                        maximum = maximum == null ? DEFAULT_YEAR_MAXIMUM : maximum;
                    }
                    return new Parameter(rs.getLong("id"), rs.getString("name"), rs.getString("label"), type,
                            rs.getBoolean("required"), rs.getString("validation_pattern"),
                            rs.getObject("max_length", Integer.class), minimum, maximum, rs.getString("option_values"));
                }, query.id());
        return new SavedQuery(query.id(), query.databaseId(), query.databaseTitle(),
                query.title(), query.description(), query.sql(), query.actions(), query.scheduled(), query.cronSchedule(), query.previewLimit(),
                query.emailTo(), query.emailSubject(), parameters, query.schedule(), query.attachmentType(),
                query.emailCc(), query.emailBody(), query.queryColor());
    }
}
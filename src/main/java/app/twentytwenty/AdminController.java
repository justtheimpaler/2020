package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final JdbcTemplate jdbc;
    private final AdministrationAccess access;

    public record ManagedUser(long id, String username, boolean enabled, boolean admin, boolean maintainer) {}
    public record ManagedRole(long id, String name, RoleGrantController.Role role, Long teamId, String teamName, boolean enabled) {}
    public record ManagedDatabase(long id, String title, boolean enabled, long teamId) {}
    public record ManagedQuery(long id, long databaseId, String databaseTitle, String title, boolean enabled, long colorId) {}
    public record ParameterTypeOption(String type, String caption) {}
    public record Catalog(List<ManagedUser> users, List<ManagedRole> roles, List<ManagedDatabase> databases,
                          List<ManagedQuery> queries, List<Color> queryColors, List<ParameterTypeOption> parameterTypes) {}
    private record RoleTarget(RoleGrantController.Role role, Long teamId, boolean enabled) {}
    private record QueryRole(long id, boolean enabled) {}
    public record NewParameter(String name, String label, ParameterType type, boolean required,
                               String pattern, Integer maxLength, BigDecimal minimum, BigDecimal maximum, String optionValues) {
        public NewParameter(String name, String label, ParameterType type, boolean required,
                            String pattern, Integer maxLength, BigDecimal minimum, BigDecimal maximum) {
            this(name, label, type, required, pattern, maxLength, minimum, maximum, null);
        }
    }
    public record NewQuery(long databaseId, String title, String description, String sql,
                           @JsonProperty(access = JsonProperty.Access.READ_ONLY) Actions actions,
                           boolean scheduled, String cronSchedule, Integer previewLimit, String emailTo,
                           String emailSubject, List<NewParameter> parameters, QuerySchedule schedule, AttachmentType attachmentType,
                            String emailCc, String emailBody, Long colorId, List<Long> roleIds) {
        public NewQuery {
            actions = Actions.forSchedule(scheduled);
            attachmentType = attachmentType == null ? AttachmentType.XLSX : attachmentType;
        }
        public NewQuery(long databaseId, String title, String description, String sql, Actions actions,
                        boolean scheduled, String cronSchedule, Integer previewLimit, String emailTo,
                        String emailSubject, List<NewParameter> parameters, QuerySchedule schedule, AttachmentType attachmentType,
                        String emailCc, String emailBody) {
            this(databaseId, title, description, sql, actions, scheduled, cronSchedule, previewLimit,
                    emailTo, emailSubject, parameters, schedule, attachmentType, emailCc, emailBody, null, null);
        }
        public NewQuery(long databaseId, String title, String description, String sql, Actions actions,
                        boolean scheduled, String cronSchedule, Integer previewLimit, String emailTo,
                        String emailSubject, List<NewParameter> parameters, QuerySchedule schedule, AttachmentType attachmentType,
                        String emailCc, String emailBody, Long colorId) {
            this(databaseId, title, description, sql, actions, scheduled, cronSchedule, previewLimit,
                    emailTo, emailSubject, parameters, schedule, attachmentType, emailCc, emailBody, colorId, null);
        }
        public NewQuery(long databaseId, String title, String description, String sql, Actions actions,
                        boolean scheduled, String cronSchedule, Integer previewLimit, String emailTo,
                        String emailSubject, List<NewParameter> parameters, QuerySchedule schedule, AttachmentType attachmentType) {
            this(databaseId, title, description, sql, actions, scheduled, cronSchedule, previewLimit,
                    emailTo, emailSubject, parameters, schedule, attachmentType, null, null);
        }
        public NewQuery(long databaseId, String title, String description, String sql, Actions actions,
                        boolean scheduled, String cronSchedule, Integer previewLimit, String emailTo,
                        String emailSubject, List<NewParameter> parameters) {
            this(databaseId, title, description, sql, actions, scheduled, cronSchedule, previewLimit,
                    emailTo, emailSubject, parameters, null, AttachmentType.XLSX);
        }
        public String effectiveCron() { return schedule == null ? blankToNull(cronSchedule) : schedule.cron(); }
        public String scheduleJson() { return schedule == null ? null : schedule.toJson(); }
    }
    public record QueryDetails(long id, boolean enabled, long assignedRoles, NewQuery definition) {}
    public record QueryStatus(boolean enabled) {}
    public record QueryAccess(long queryId, String addedBy, java.time.LocalDateTime addedAt) {}
    public record QueryAccessHistory(long id, long queryId, String addedBy, java.time.LocalDateTime addedAt,
                                     String removedBy, java.time.LocalDateTime removedAt) {}

    public AdminController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.access = new AdministrationAccess(jdbc);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> administrationError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to complete the administration request" : exception.getReason()));
    }

    @GetMapping("/catalog")
    public Catalog catalog(Principal principal) {
        boolean admin = access.requireManagement(principal);
        Long activeTeamId = access.activeTeamId(principal, admin);
        return new Catalog(jdbc.query("""
                select u.id, u.username, u.enabled,
                  exists(select 1 from "grant" g join role r on r.id = g.role_id
                    where g.user_id = u.id and r.role_type = 'ADMIN' and r.team_id is null and r.enabled and g.revoked_at is null) as admin,
                  exists(select 1 from "grant" g join role r on r.id = g.role_id join team t on t.id = r.team_id
                    where g.user_id = u.id and r.role_type = 'TEAM MAINTAINER' and r.enabled and g.revoked_at is null and t.enabled) as maintainer
                from profile u order by u.username
                """,
                (rs, row) -> new ManagedUser(rs.getLong("id"), rs.getString("username"),
                        rs.getBoolean("enabled"), rs.getBoolean("admin"), rs.getBoolean("maintainer"))),
                jdbc.query("""
                        select r.id, r.name, r.role_type, r.team_id, t.name as team_name, r.enabled and t.enabled as enabled
                        from role r join team t on t.id = r.team_id
                        where r.role_type = 'QUERY USER' and (? or exists (
                          select 1 from profile u join \"grant\" g on g.user_id = u.id
                          join role mr on mr.id = g.role_id
                          where u.username = ? and u.enabled and g.revoked_at is null
                            and mr.role_type = 'TEAM MAINTAINER' and mr.enabled and mr.team_id = r.team_id and t.enabled
                            and r.team_id = ?))
                        order by t.name, r.name, r.id
                        """, (rs, row) -> new ManagedRole(rs.getLong("id"), rs.getString("name"),
                        RoleGrantController.Role.fromRoleType(rs.getString("role_type")), rs.getObject("team_id", Long.class),
                        rs.getString("team_name"), rs.getBoolean("enabled")), admin, principal.getName(), activeTeamId),
                jdbc.query("""
                        select id, title, enabled, team_id from "database" d where ? or exists (
                          select 1 from profile u join "grant" g on g.user_id = u.id
                          join role r on r.id = g.role_id join team t on t.id = r.team_id
                          where d.team_id = t.id and u.username = ? and u.enabled and r.role_type = 'TEAM MAINTAINER'
                            and r.enabled and g.revoked_at is null and t.enabled and d.team_id = ?)
                        order by title
                        """, (rs, row) -> new ManagedDatabase(rs.getLong("id"), rs.getString("title"), rs.getBoolean("enabled"), rs.getLong("team_id")),
                        admin, principal.getName(), activeTeamId),
                jdbc.query("""
                        select q.id, q.database_id, d.title as database_title, q.title, q.enabled and d.enabled as enabled, q.color_id
                        from "query" q join "database" d on d.id = q.database_id and d.team_id = q.team_id
                        where ? or exists (select 1 from profile u join "grant" g on g.user_id = u.id
                          join role r on r.id = g.role_id join team t on t.id = r.team_id
                          where d.team_id = t.id and u.username = ? and u.enabled and r.role_type = 'TEAM MAINTAINER'
                            and r.enabled and g.revoked_at is null and t.enabled and d.team_id = ?)
                        order by d.title, q.title
                        """, (rs, row) -> new ManagedQuery(rs.getLong("id"), rs.getLong("database_id"),
                        rs.getString("database_title"), rs.getString("title"), rs.getBoolean("enabled"), rs.getLong("color_id")),
                        admin, principal.getName(), activeTeamId), jdbc.query("select id, rbg, vivid_color from color order by id",
                        (rs, row) -> new Color(rs.getLong("id"), rs.getString("rbg"), rs.getBoolean("vivid_color"))),
                jdbc.query("select type, caption from parameter_type order by ordering",
                        (rs, row) -> new ParameterTypeOption(rs.getString("type"), rs.getString("caption"))));
    }

    @GetMapping("/roles/{roleId}/queries")
    public List<QueryAccess> assignments(Principal principal, @PathVariable long roleId) {
        boolean admin = access.requireManagement(principal);
        var target = role(roleId);
        if (target.role() != RoleGrantController.Role.QUERY_USER)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only query user roles can have query access");
        if (admin) return jdbc.query("""
                select a.query_id, added.username as added_by, a.added_at
                from access a join profile added on added.id = a.added_by
                where a.role_id = ? and a.removed_at is null order by a.query_id
                """, (rs, row) -> new QueryAccess(rs.getLong("query_id"), rs.getString("added_by"),
                rs.getObject("added_at", java.time.LocalDateTime.class)), roleId);
        access.requireTeam(principal, false, target.teamId());
        return jdbc.query("""
                  select a.query_id, added.username as added_by, a.added_at
                  from access a join profile added on added.id = a.added_by
                  join "query" q on q.id = a.query_id and q.team_id = a.team_id
                where a.role_id = ? and a.removed_at is null and exists (
                  select 1 from "query" scoped_query join "database" d
                    on d.id = scoped_query.database_id and d.team_id = scoped_query.team_id
                  join profile u on u.username = ? and u.enabled
                  join "grant" g on g.user_id = u.id join role r on r.id = g.role_id join team t on t.id = r.team_id
                  where scoped_query.id = a.query_id and scoped_query.team_id = a.team_id
                    and r.role_type = 'TEAM MAINTAINER' and r.enabled and g.revoked_at is null and t.enabled
                    and d.team_id = r.team_id)
                order by a.query_id
                """, (rs, row) -> new QueryAccess(rs.getLong("query_id"), rs.getString("added_by"),
                rs.getObject("added_at", java.time.LocalDateTime.class)), roleId, principal.getName());
    }

    @GetMapping("/roles/{roleId}/queries/{queryId}/history")
    @Transactional(readOnly = true)
    public List<QueryAccessHistory> assignmentHistory(Principal principal, @PathVariable long roleId,
                                                      @PathVariable long queryId) {
        boolean admin = access.requireManagement(principal);
        var target = role(roleId);
        if (target.role() != RoleGrantController.Role.QUERY_USER)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only query user roles can have query access");
        if (!admin) access.requireTeam(principal, false, target.teamId());
        requireQuery(queryId);
        access.requireQuery(principal, admin, queryId);
        return jdbc.query("""
                select a.id, a.query_id, added.username as added_by, a.added_at, removed.username as removed_by, a.removed_at
                from access a join profile added on added.id = a.added_by
                left join profile removed on removed.id = a.removed_by
                where a.role_id = ? and a.query_id = ? order by a.added_at, a.id
                """, (rs, row) -> new QueryAccessHistory(rs.getLong("id"), rs.getLong("query_id"), rs.getString("added_by"),
                rs.getObject("added_at", java.time.LocalDateTime.class), rs.getString("removed_by"),
                rs.getObject("removed_at", java.time.LocalDateTime.class)), roleId, queryId);
    }

    @PutMapping("/roles/{roleId}/queries/{queryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void assign(Principal principal, @PathVariable long roleId, @PathVariable long queryId) {
        boolean admin = access.requireManagement(principal);
        var target = role(roleId);
        if (target.role() != RoleGrantController.Role.QUERY_USER || !target.enabled())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select an enabled query user role");
        if (!admin) access.requireTeam(principal, false, target.teamId());
        access.requireQuery(principal, admin, queryId);
        if (!lockQuery(queryId))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Disabled queries or databases cannot be assigned to users");
        access.requireQuery(principal, admin, queryId);
        int inserted = jdbc.update("""
                insert into access(role_id, team_id, role_type, query_id, added_by, added_at, removed_by, removed_at)
                select r.id, r.team_id, r.role_type, q.id,
                  (select id from profile where username = ? and enabled order by id limit 1), current_timestamp, null, null
                from role r join "query" q on q.team_id = r.team_id
                join team t on t.id = r.team_id
                where r.id = ? and q.id = ? and r.role_type = 'QUERY USER' and r.enabled and t.enabled
                  and not exists (select 1 from access a where a.role_id = r.id and a.query_id = q.id and a.removed_at is null)
                """, principal.getName(), roleId, queryId);
        if (inserted == 0 && !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from access a where a.role_id = ? and a.query_id = ? and a.removed_at is null)
                """, Boolean.class, roleId, queryId)))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The role must belong to the query's team");
    }

    @DeleteMapping("/roles/{roleId}/queries/{queryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void remove(Principal principal, @PathVariable long roleId, @PathVariable long queryId) {
        boolean admin = access.requireManagement(principal);
        var target = role(roleId);
        if (target.role() != RoleGrantController.Role.QUERY_USER)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only query user roles can have query access");
        if (!admin) access.requireTeam(principal, false, target.teamId());
        requireQuery(queryId);
        access.requireQuery(principal, admin, queryId);
        lockQuery(queryId);
        access.requireQuery(principal, admin, queryId);
        jdbc.update("update access set removed_by = (select id from profile where username = ? and enabled order by id limit 1), removed_at = current_timestamp where role_id = ? and query_id = ? and removed_at is null",
                principal.getName(), roleId, queryId);
    }

    private RoleTarget role(long id) {
        var matches = jdbc.query("""
                select r.role_type, r.team_id, r.enabled and coalesce(t.enabled, true) as enabled
                from role r left join team t on t.id = r.team_id where r.id = ?
                """,
                (rs, row) -> new RoleTarget(RoleGrantController.Role.fromRoleType(rs.getString("role_type")),
                        rs.getObject("team_id", Long.class), rs.getBoolean("enabled")), id);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Role not found");
        return matches.getFirst();
    }

    private void requireQuery(long id) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from \"query\" where id = ?)", Boolean.class, id)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Query not found");
    }

    private boolean lockQuery(long id) {
        // All assignment/status/edit operations serialize on the same "query" row.
        var states = jdbc.queryForList("""
                select q.enabled and d.enabled as enabled from "query" q
                join "database" d on d.id = q.database_id and d.team_id = q.team_id where q.id = ? for update of q, d
                """, Boolean.class, id);
        if (states.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Query not found");
        return Boolean.TRUE.equals(states.getFirst());
    }

    @GetMapping("/queries/{queryId}")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public QueryDetails detail(Principal principal, @PathVariable long queryId) {
        boolean admin = access.requireManagement(principal);
        access.requireQuery(principal, admin, queryId);
        var matches = jdbc.query("""
                select q.*, (select count(*) from access a where a.query_id = q.id and a.removed_at is null) as assigned_roles
                from "query" q where q.id = ?
                """, (rs, row) -> new QueryDetails(rs.getLong("id"), rs.getBoolean("enabled"), rs.getLong("assigned_roles"),
                new NewQuery(rs.getLong("database_id"), rs.getString("title"), rs.getString("description"), rs.getString("sql_text"),
                        Actions.forSchedule(rs.getBoolean("scheduled")),
                        rs.getBoolean("scheduled"), rs.getString("cron_schedule"), rs.getInt("preview_limit"),
                        rs.getString("email_to"), rs.getString("email_subject"), List.of(),
                        QuerySchedule.fromJson(rs.getString("schedule_options")), AttachmentType.valueOf(rs.getString("attachment_type")),
                        rs.getString("email_cc"), rs.getString("email_body"), rs.getLong("color_id"))), queryId);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Query not found");
        var details = matches.getFirst();
        var parameters = jdbc.query("select * from parameter where query_id = ? order by position, id",
                (rs, row) -> new NewParameter(rs.getString("name"), rs.getString("label"), ParameterType.fromDatabase(rs.getString("type")),
                        rs.getBoolean("required"), rs.getString("validation_pattern"), rs.getObject("max_length", Integer.class),
                        rs.getBigDecimal("minimum"), rs.getBigDecimal("maximum"), rs.getString("option_values")), queryId);
        var query = details.definition();
        var roleIds = jdbc.queryForList("select role_id from access where query_id = ? and removed_at is null order by role_id", Long.class, queryId);
        return new QueryDetails(details.id(), details.enabled(), details.assignedRoles(), new NewQuery(query.databaseId(), query.title(),
                query.description(), query.sql(), query.actions(), query.scheduled(), query.cronSchedule(), query.previewLimit(),
                query.emailTo(), query.emailSubject(), parameters, query.schedule(), query.attachmentType(),
                query.emailCc(), query.emailBody(), query.colorId(), roleIds));
    }

    @PutMapping("/queries/{queryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void update(Principal principal, @PathVariable long queryId, @RequestBody NewQuery query) {
        boolean admin = access.requireManagement(principal);
        access.requireQuery(principal, admin, queryId);
        validate(query);
        boolean assignable = lockQuery(queryId);
        access.requireQuery(principal, admin, queryId);
        access.requireDatabase(principal, admin, query.databaseId());
        requireEnabledDatabase(query.databaseId());
        validateRoleIds(query);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from access a join "query" current_query
                  on current_query.id = a.query_id and current_query.team_id = a.team_id
                where a.query_id = ? and current_query.team_id <>
                  (select team_id from "database" where id = ?))
                """, Boolean.class, queryId, query.databaseId())))
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Remove role access before moving a query to another team");
        // Delete before changing scheduled: parameters reference the composite (id, scheduled) key.
        // The entire replacement rolls back if any update or parameter insert fails.
        jdbc.update("delete from parameter where query_id = ?", queryId);
        jdbc.update("""
                update "query" set team_id = (select team_id from "database" where id = ?), database_id = ?, title = ?, description = ?, sql_text = ?,
                  scheduled = ?, cron_schedule = ?, preview_limit = ?,
                  email_to = ?, email_subject = ?, schedule_options = cast(? as jsonb), attachment_type = ?,
                  email_cc = ?, email_body = ?, color_id = coalesce(?, color_id),
                  modified_by = (select id from profile where username = ? and enabled order by id limit 1),
                  modified_at = current_timestamp where id = ?
                """, query.databaseId(), query.databaseId(), query.title().trim(), query.description() == null ? "" : query.description(), query.sql(),
                query.scheduled(), query.effectiveCron(),
                query.previewLimit() == null ? 10000 : query.previewLimit(), blankToNull(EmailRecipients.normalize(query.emailTo(), query.scheduled())), blankToNull(query.emailSubject()),
                query.scheduleJson(), query.attachmentType().name(), blankToNull(EmailRecipients.normalize(query.emailCc(), false)),
                blankToNull(query.emailBody()), query.colorId(), principal.getName(), queryId);
        saveParameters(queryId, query);
        synchronizeRoleAssignments(principal, queryId, query, assignable);
    }

    @PutMapping("/queries/{queryId}/enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void status(Principal principal, @PathVariable long queryId, @RequestBody QueryStatus status) {
        boolean admin = access.requireManagement(principal);
        access.requireQuery(principal, admin, queryId);
        lockQuery(queryId);
        access.requireQuery(principal, admin, queryId);
        if (!status.enabled() && Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from access where query_id = ? and removed_at is null)", Boolean.class, queryId)))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Query is in use. Remove all role access before disabling it");
        jdbc.update("update \"query\" set enabled = ?, modified_by = (select id from profile where username = ? and enabled order by id limit 1), modified_at = current_timestamp where id = ?",
                status.enabled(), principal.getName(), queryId);
    }

    private void requireEnabledDatabase(long databaseId) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from \"database\" where id = ? and enabled)", Boolean.class, databaseId)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select an enabled database");
    }

    @PostMapping("/queries")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Long> create(Principal principal, @RequestBody NewQuery query) {
        boolean admin = access.requireManagement(principal);
        validate(query);
        validateRoleIds(query);
        access.requireDatabase(principal, admin, query.databaseId());
        requireEnabledDatabase(query.databaseId());
        Long colorId = query.colorId();
        if (colorId == null) {
            var suggestions = jdbc.queryForList("""
                    select c.id from color c
                    left join "query" q on q.color_id = c.id and q.database_id = ?
                    group by c.id order by count(q.id), c.id limit 1
                    """, Long.class, query.databaseId());
            if (suggestions.isEmpty()) throw new ParameterValidator.InvalidParameters(
                    Map.of("colorId", "No query colors are configured"));
            colorId = suggestions.getFirst();
        }
        Long id = jdbc.queryForObject("""
                insert into "query"(team_id, database_id, title, description, sql_text,
                  scheduled, cron_schedule, preview_limit, email_to, email_subject, schedule_options, attachment_type, email_cc, email_body, color_id,
                  created_by, created_at, enabled)
                values ((select team_id from "database" where id = ?), ?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb), ?, ?, ?, ?,
                  (select id from profile where username = ? and enabled order by id limit 1), current_timestamp, true) returning id
                """, Long.class, query.databaseId(), query.databaseId(), query.title().trim(), query.description() == null ? "" : query.description(),
                query.sql(), query.scheduled(),
                query.effectiveCron(), query.previewLimit() == null ? 10000 : query.previewLimit(),
                blankToNull(EmailRecipients.normalize(query.emailTo(), query.scheduled())), blankToNull(query.emailSubject()),
                query.scheduleJson(), query.attachmentType().name(), blankToNull(EmailRecipients.normalize(query.emailCc(), false)),
                blankToNull(query.emailBody()), colorId, principal.getName());
        if (id == null) throw new IllegalStateException("Query ID was not returned");
        saveParameters(id, query);
        synchronizeRoleAssignments(principal, id, query, true);
        return Map.of("id", id);
    }

    private void validateRoleIds(NewQuery query) {
        if (query.roleIds() == null) return;
        if (query.roleIds().stream().anyMatch(id -> id == null || id <= 0)
                || new LinkedHashSet<>(query.roleIds()).size() != query.roleIds().size())
            throw new ParameterValidator.InvalidParameters(Map.of("roleIds", "Choose each query-user role at most once"));
    }

    private void synchronizeRoleAssignments(Principal principal, long queryId, NewQuery query, boolean assignable) {
        if (query.roleIds() == null) return;
        var selected = new LinkedHashSet<>(query.roleIds());
        var eligibleRoles = new LinkedHashMap<Long, Boolean>();
        if (!selected.isEmpty()) {
            String placeholders = String.join(",", java.util.Collections.nCopies(selected.size(), "?"));
            var matches = jdbc.query("""
                    select r.id, r.enabled and t.enabled as enabled from role r
                    join team t on t.id = r.team_id join "database" d on d.id = ? and d.team_id = r.team_id
                    where r.role_type = 'QUERY USER' and r.id in (""" + placeholders + ")",
                    (rs, row) -> new QueryRole(rs.getLong("id"), rs.getBoolean("enabled")),
                    java.util.stream.Stream.concat(java.util.stream.Stream.of(query.databaseId()), selected.stream())
                            .toArray());
            matches.forEach(role -> eligibleRoles.put(role.id(), role.enabled()));
        }
        if (!eligibleRoles.keySet().equals(selected))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Select query-user roles belonging to the query's team");

        var active = new LinkedHashSet<>(jdbc.queryForList(
                "select role_id from access where query_id = ? and removed_at is null", Long.class, queryId));
        for (Long roleId : selected) {
            if (!eligibleRoles.get(roleId) && !active.contains(roleId))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Disabled roles cannot be assigned to a query");
            if (!active.contains(roleId) && !assignable)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Disabled queries or databases cannot be assigned to users");
        }
        var removed = active.stream().filter(roleId -> !selected.contains(roleId)).toList();
        for (Long roleId : removed) jdbc.update("""
                update access set removed_by = (select id from profile where username = ? and enabled order by id limit 1),
                  removed_at = current_timestamp where role_id = ? and query_id = ? and removed_at is null
                """, principal.getName(), roleId, queryId);
        for (Long roleId : selected) {
            if (active.contains(roleId)) continue;
            int inserted = jdbc.update("""
                    insert into access(role_id, team_id, role_type, query_id, added_by, added_at, removed_by, removed_at)
                    select r.id, r.team_id, r.role_type, q.id,
                      (select id from profile where username = ? and enabled order by id limit 1), current_timestamp, null, null
                    from role r join team t on t.id = r.team_id join "query" q on q.team_id = r.team_id
                    join "database" d on d.id = q.database_id and d.team_id = q.team_id
                    where r.id = ? and q.id = ? and r.role_type = 'QUERY USER' and r.enabled and t.enabled and q.enabled and d.enabled
                    and not exists (select 1 from access a where a.role_id = r.id and a.query_id = q.id and a.removed_at is null)
                    """, principal.getName(), roleId, queryId);
            if (inserted == 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Disabled queries or databases cannot be assigned to users");
        }
    }

    private void saveParameters(long id, NewQuery query) {
        if (query.parameters() != null) {
            int position = 0;
            for (var parameter : query.parameters()) {
                BigDecimal minimum = parameter.minimum();
                BigDecimal maximum = parameter.maximum();
                if (parameter.type() == ParameterType.YEAR) {
                    minimum = minimum == null ? DEFAULT_YEAR_MINIMUM : minimum;
                    maximum = maximum == null ? DEFAULT_YEAR_MAXIMUM : maximum;
                }
                jdbc.update("""
                        insert into parameter(query_id, query_scheduled, position, name, label, type, required,
                          validation_pattern, max_length, minimum, maximum, option_values) values (?, false, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, id, ++position, parameter.name(), parameter.label().trim(), parameter.type().databaseValue(),
                        parameter.required(), parameter.type().supportsPattern() ? patternOrNull(parameter.pattern()) : null,
                        parameter.type().supportsMaxLength() ? parameter.maxLength() : null,
                        minimum, maximum, ParameterChoices.normalize(parameter.type(), parameter.optionValues()));
            }
        }
    }

    private void validate(NewQuery query) {
        validate(query, false);
        if (query.colorId() != null && !Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from color where id = ?)", Boolean.class, query.colorId())))
            throw new ParameterValidator.InvalidParameters(Map.of("colorId", "Choose a color from the query palette"));
    }

    static void validatePreview(NewQuery query) {
        validate(query, true);
    }

    private static void validate(NewQuery query, boolean preview) {
        var errors = new LinkedHashMap<String, String>();
        if (query == null) throw new ParameterValidator.InvalidParameters(Map.of("definition", "Query definition is required"));
        if (query.databaseId() <= 0) errors.put("databaseId", "Select a database");
        if (!preview) {
            text(errors, "title", query.title(), 200, true);
            text(errors, "description", query.description(), 10000, false);
            if (query.colorId() != null && query.colorId() <= 0)
                errors.put("colorId", "Choose a color from the query palette");
        }
        text(errors, "sql", query.sql(), 100000, true);
        if (query.sql() != null && !query.sql().stripLeading().matches("(?is)^(SELECT|WITH)\\b.*"))
            errors.put("sql", "Only read-only SELECT or WITH queries are supported");
        if (query.previewLimit() != null && (query.previewLimit() < 1 || query.previewLimit() > 20000))
            errors.put("previewLimit", "Preview limit must be between 1 and 20000");
        if (!preview) {
            recipients(errors, "emailTo", query.emailTo(), query.scheduled());
            recipients(errors, "emailCc", query.emailCc(), false);
            text(errors, "emailBody", query.emailBody(), 1000, false);
            text(errors, "emailSubject", query.emailSubject(), 200, false);
            if (query.emailSubject() != null && query.emailSubject().matches("(?s).*[\\r\\n].*"))
                errors.put("emailSubject", "Email headers must not contain line breaks");
            String cron = blankToNull(query.cronSchedule());
            if (query.schedule() != null) {
                var scheduleErrors = query.schedule().errors();
                errors.putAll(scheduleErrors);
                if (!query.scheduled()) errors.put("schedule", "Automation requires a scheduled query");
                cron = scheduleErrors.isEmpty() ? query.effectiveCron() : null;
            }
            if (query.scheduled() && !QuerySchedule.isValidCron(cron))
                errors.put("cronSchedule", "Scheduled queries require a valid Quartz cron expression");
            else if (!query.scheduled() && cron != null)
                errors.put("cronSchedule", "Automation requires a scheduled query");
        }
        var parameters = query.parameters() == null ? List.<NewParameter>of() : query.parameters();
        if (parameters.size() > 100) errors.put("parameters", "At most 100 parameters are allowed");
        if (query.scheduled() && !parameters.isEmpty()) errors.put("parameters", "Scheduled queries cannot have parameters");
        var names = new LinkedHashSet<String>();
        var bindingNames = new LinkedHashSet<String>();
        for (int i = 0; i < parameters.size() && i < 100; i++) {
            var parameter = parameters.get(i);
            String key = "parameters[" + i + "]";
            if (parameter == null) { errors.put(key, "Parameter definition is required"); continue; }
            if (parameter.name() == null || !parameter.name().matches("[A-Za-z][A-Za-z0-9_]{0,99}")
                    || !names.add(parameter.name())) errors.put(key + ".name", "Use a unique SQL parameter name (letters, digits, underscore)");
            text(errors, key + ".label", parameter.label(), 200, true);
            if (parameter.type() == null) errors.put(key + ".type", "Select a parameter type");
            else if (parameter.name() != null) {
                for (String name : parameter.type().bindingNames(parameter.name())) {
                    if (!bindingNames.add(name)) errors.put(key + ".name", "SQL binding names must be unique, including expanded range and year-month names");
                }
            }
            if ((parameter.type() == null || parameter.type().supportsMaxLength()) && parameter.maxLength() != null
                    && (parameter.maxLength() < 1 || parameter.maxLength() > 4096))
                errors.put(key + ".maxLength", "Maximum length must be between 1 and 4096");
            if (parameter.type() == ParameterType.YEAR) {
                BigDecimal minimum = parameter.minimum() == null ? DEFAULT_YEAR_MINIMUM : parameter.minimum();
                BigDecimal maximum = parameter.maximum() == null ? DEFAULT_YEAR_MAXIMUM : parameter.maximum();
                if (!validYearBound(minimum))
                    errors.put(key + ".minimum", "Minimum year must be a whole year from 1 to 9999");
                if (!validYearBound(maximum))
                    errors.put(key + ".maximum", "Maximum year must be a whole year from 1 to 9999");
                if (minimum.compareTo(maximum) > 0)
                    errors.put(key + ".minimum", "Minimum year must not exceed maximum year");
            } else if (parameter.type() != ParameterType.NUMERIC
                    && (parameter.minimum() != null || parameter.maximum() != null)) {
                errors.put(key + ".minimum", "Only numeric and year parameters support minimum and maximum");
            } else if (parameter.type() == ParameterType.NUMERIC && parameter.minimum() != null
                    && parameter.maximum() != null && parameter.minimum().compareTo(parameter.maximum()) > 0) {
                errors.put(key + ".minimum", "Minimum must not exceed maximum");
            }
            if (parameter.type() != null && parameter.type().selectChoice()) {
                try { ParameterChoices.parse(parameter.type(), parameter.optionValues()); }
                catch (IllegalArgumentException exception) { errors.put(key + ".optionValues", exception.getMessage()); }
            } else if (blankToNull(parameter.optionValues()) != null) {
                errors.put(key + ".optionValues", "Only choice parameters support a choice list");
            }
            if (parameter.type() == ParameterType.BOOLEAN && (blankToNull(parameter.pattern()) != null || parameter.maxLength() != null))
                errors.put(key + ".type", "Boolean parameters do not use text validation rules");
            String pattern = patternOrNull(parameter.pattern());
            if (pattern != null && parameter.type() != null && parameter.type().supportsPattern()) {
                if (pattern.length() > 200) errors.put(key + ".pattern", "Pattern must not exceed 200 characters");
                else try { Pattern.compile(pattern); }
                catch (PatternSyntaxException ex) { errors.put(key + ".pattern", "Enter a valid Java regular expression"); }
            }
        }
        if (errors.isEmpty()) {
            try {
                var parsed = NamedParameterUtils.parseSqlStatement(query.sql());
                var placeholders = new LinkedHashSet<String>();
                var named = NamedParameterUtils.buildSqlParameterList(parsed, new MapSqlParameterSource());
                named.forEach(parameter -> placeholders.add(parameter.getName()));
                if (!placeholders.equals(bindingNames)) errors.put("parameters", "Parameter definitions must match the named SQL placeholders exactly (ranges use _from/_to; year-month values use _year/_month)");
                var bindings = new MapSqlParameterSource();
                bindingNames.forEach(name -> bindings.addValue(name, null));
                if (NamedParameterUtils.buildValueArray(parsed, bindings, null).length != named.size())
                    errors.put("sql", "Use named SQL parameters, not positional placeholders");
            } catch (IllegalArgumentException | org.springframework.dao.InvalidDataAccessApiUsageException ex) {
                errors.put("sql", "Use named SQL parameters, not positional placeholders");
            }
        }
        if (!errors.isEmpty()) throw new ParameterValidator.InvalidParameters(errors);
    }

    private static boolean validYearBound(BigDecimal bound) {
        return bound.compareTo(BigDecimal.ONE) >= 0 && bound.compareTo(BigDecimal.valueOf(9999)) <= 0
                && bound.stripTrailingZeros().scale() <= 0;
    }

    private static void recipients(Map<String, String> errors, String field, String value, boolean required) {
        try { EmailRecipients.normalize(value, required); }
        catch (IllegalArgumentException exception) { errors.put(field, exception.getMessage()); }
    }

    private static void text(Map<String, String> errors, String field, String value, int limit, boolean required) {
        if (required && (value == null || value.isBlank())) errors.put(field, "This field is required");
        else if (value != null && value.length() > limit) errors.put(field, "Maximum length is " + limit);
    }

    private static String blankToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private static String patternOrNull(String value) { return value == null || value.isBlank() ? null : value; }
}
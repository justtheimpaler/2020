package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

@SuppressWarnings("unchecked")
class CatalogRepositoryTests {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CatalogRepository catalog = new CatalogRepository(jdbc);

    private ResultSet queryRow(long id, boolean scheduled) throws SQLException {
        var row = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(id);
        when(row.getLong("database_id")).thenReturn(1L);
        when(row.getString("database_title")).thenReturn("Accounting");
        when(row.getString("config_code")).thenReturn("accounting");
        when(row.getString("title")).thenReturn("Query " + id);
        when(row.getString("query_color")).thenReturn(id == 101 ? "#b91c1c" : "#15803d");
        when(row.getString("description")).thenReturn("Description");
        when(row.getString("sql_text")).thenReturn(scheduled ? "select 1" : "select :amount");
        when(row.getBoolean("scheduled")).thenReturn(scheduled);
        when(row.getString("cron_schedule")).thenReturn(scheduled ? "0 0 8 * * ?" : null);
        when(row.getString("attachment_type")).thenReturn("XLSX");
        when(row.getString("email_cc")).thenReturn("audit@example.com");
        when(row.getString("email_body")).thenReturn("Please review the attached report.");
        when(row.getBoolean(startsWith("allow_"))).thenThrow(new SQLException("Permission columns no longer exist"));
        when(row.getInt("preview_limit")).thenReturn(100);
        when(row.getString("database_foreground_color")).thenReturn("#30343b");
        when(row.getString("database_background_color")).thenReturn("#fff8f0");
        when(row.getString("database_accent_color")).thenReturn("#f6b26b");
        return row;
    }

    private void authorizedRow(long id, ResultSet row) {
        doAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)))
                .when(jdbc).query(contains("from saved_query"), any(RowMapper.class), eq("alice"), eq(id));
    }

    private Parameter parameterRow(long queryId) throws SQLException {
        var row = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(10L);
        when(row.getString("name")).thenReturn("amount");
        when(row.getString("label")).thenReturn("Minimum amount");
        when(row.getString("type")).thenReturn("NUMERIC");
        when(row.getBoolean("required")).thenReturn(true);
        when(row.getObject("max_length", Integer.class)).thenReturn(20);
        when(row.getBigDecimal("minimum")).thenReturn(BigDecimal.ZERO);
        when(row.getBigDecimal("maximum")).thenReturn(BigDecimal.valueOf(100));
        doAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)))
                .when(jdbc).query(contains("from query_parameter"), any(RowMapper.class), eq(queryId));
        return new Parameter(10, "amount", "Minimum amount", ParameterType.NUMERIC,
                true, null, 20, BigDecimal.ZERO, BigDecimal.valueOf(100));
    }

    @Test
    void scheduledQueriesHaveNoParametersAndSkipParameterLookup() throws Exception {
        authorizedRow(101, queryRow(101, true));

        var query = catalog.authorized("alice", 101);

        assertTrue(query.scheduled());
        assertEquals("0 0 8 * * ?", query.cronSchedule());
        assertTrue(query.parameters().isEmpty());
        assertTrue(query.card().scheduled());
        assertEquals("#b91c1c", query.queryColor());
        assertEquals(query.queryColor(), query.card().queryColor());
        assertEquals(query.cronSchedule(), query.card().cronSchedule());
        assertTrue(query.card().parameters().isEmpty());
        assertTrue(query.permits(Action.PREVIEW));
        assertTrue(query.permits(Action.CSV));
        assertTrue(query.permits(Action.XLSX));
        assertTrue(query.permits(Action.EMAIL));
        assertEquals(new Actions(true, true, true, true), query.actions());
        assertTrue(query.card().actions().email());
        assertEquals(AttachmentType.XLSX, query.attachmentType());
        assertEquals("audit@example.com", query.emailCc());
        assertEquals("Please review the attached report.", query.emailBody());
        verify(jdbc).query(contains("u.enabled and q.enabled and d.enabled"),
                any(RowMapper.class), eq("alice"), eq(101L));
        verifyNoMoreInteractions(jdbc);
    }

    @Test
    void yearParametersWithoutStoredBoundsUseDefaultBounds() throws Exception {
        authorizedRow(103, queryRow(103, false));
        var parameterRow = mock(ResultSet.class);
        when(parameterRow.getLong("id")).thenReturn(11L);
        when(parameterRow.getString("name")).thenReturn("year");
        when(parameterRow.getString("label")).thenReturn("Year");
        when(parameterRow.getString("type")).thenReturn("YEAR");
        when(parameterRow.getBoolean("required")).thenReturn(true);
        doAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(parameterRow, 0)))
                .when(jdbc).query(contains("from query_parameter"), any(RowMapper.class), eq(103L));

        var query = catalog.authorized("alice", 103);

        assertEquals(DEFAULT_YEAR_MINIMUM, query.parameters().getFirst().minimum());
        assertEquals(DEFAULT_YEAR_MAXIMUM, query.parameters().getFirst().maximum());
    }

    @Test
    void interactiveQueriesLoadOnlyNonScheduledParameterRows() throws Exception {
        var row = queryRow(102, false);
        when(row.getString("attachment_type")).thenReturn("CSV");
        authorizedRow(102, row);
        var parameter = parameterRow(102);

        var query = catalog.authorized("alice", 102);

        assertFalse(query.scheduled());
        assertEquals(new Actions(true, true, true, false), query.actions());
        assertTrue(query.permits(Action.PREVIEW));
        assertTrue(query.permits(Action.CSV));
        assertTrue(query.permits(Action.XLSX));
        assertFalse(query.permits(Action.EMAIL));
        assertFalse(query.card().actions().email());
        assertEquals(AttachmentType.CSV, query.attachmentType());
        assertFalse(query.card().scheduled());
        assertEquals("#15803d", query.queryColor());
        assertEquals(query.queryColor(), query.card().queryColor());
        assertEquals(List.of(parameter), query.parameters());
        assertEquals(query.parameters(), query.card().parameters());
        assertEquals(100, query.previewLimit());
        assertEquals("audit@example.com", query.emailCc());
        assertEquals("Please review the attached report.", query.emailBody());
        verify(jdbc).query(contains("and q.id = ?"), any(RowMapper.class), eq("alice"), eq(102L));
        verify(jdbc).query(contains("query_scheduled = false order by position, id"),
                any(RowMapper.class), eq(102L));
        verifyNoMoreInteractions(jdbc);
    }

    @Test
    void interactiveQueriesRemainInteractiveWithoutParameterDefinitions() throws Exception {
        authorizedRow(102, queryRow(102, false));

        var query = catalog.authorized("alice", 102);

        assertFalse(query.scheduled());
        assertTrue(query.parameters().isEmpty());
        assertFalse(query.card().scheduled());
        verify(jdbc).query(contains("from query_parameter"), any(RowMapper.class), eq(102L));
    }

    @Test
    void groupsPreserveSchedulesParametersAndDatabaseTheme() throws Exception {
        var scheduled = queryRow(101, true);
        var interactive = queryRow(102, false);
        doAnswer(invocation -> {
            var mapper = invocation.<RowMapper<?>>getArgument(1);
            return List.of(mapper.mapRow(scheduled, 0), mapper.mapRow(interactive, 1));
        }).when(jdbc).query(contains("order by d.title, q.title"), any(RowMapper.class), eq("alice"));
        var parameter = parameterRow(102);

        var groups = catalog.groups("alice");

        assertEquals(1, groups.size());
        var group = groups.getFirst();
        assertEquals("Accounting", group.title());
        assertEquals("#30343b", group.foregroundColor());
        assertEquals("#fff8f0", group.backgroundColor());
        assertEquals("#f6b26b", group.accentColor());
        assertEquals(2, group.queries().size());
        assertEquals("#b91c1c", group.queries().getFirst().queryColor());
        assertEquals("#15803d", group.queries().get(1).queryColor());
        assertTrue(group.queries().getFirst().scheduled());
        assertTrue(group.queries().getFirst().parameters().isEmpty());
        assertFalse(group.queries().get(1).scheduled());
        assertEquals(List.of(parameter), group.queries().get(1).parameters());
        verify(jdbc).query(contains("order by d.title, q.title"), any(RowMapper.class), eq("alice"));
        verify(jdbc).query(contains("query_scheduled = false"), any(RowMapper.class), eq(102L));
        verifyNoMoreInteractions(jdbc);
    }

    @Test
    void scheduleLookupMapsCronAndRequiresEligibleQueriesWithoutUserGrants() throws Exception {
        var row = queryRow(101, true);
        doAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)))
                .when(jdbc).query(contains("where q.enabled and d.enabled"), any(RowMapper.class));

        var scheduled = catalog.scheduledQueries();

        assertEquals(1, scheduled.size());
        assertTrue(scheduled.getFirst().scheduled());
        assertEquals("0 0 8 * * ?", scheduled.getFirst().cronSchedule());
        assertEquals("audit@example.com", scheduled.getFirst().emailCc());
        assertEquals("Please review the attached report.", scheduled.getFirst().emailBody());
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class));
        assertTrue(sql.getValue().contains("c.rbg as query_color"));
        assertTrue(sql.getValue().contains("join color c on c.id = q.color_id"));
        assertFalse(sql.getValue().contains("q.query_color"));
        assertTrue(sql.getValue().contains("q.scheduled"));
        assertFalse(sql.getValue().contains("allow_email"));
        assertTrue(sql.getValue().contains("nullif(trim(q.email_to), '') is not null"));
        assertTrue(sql.getValue().contains("nullif(trim(q.cron_schedule), '') is not null"));
        assertTrue(sql.getValue().contains("not exists (select 1 from query_parameter"));
        assertFalse(sql.getValue().contains("query_access"));
    }

    @Test
    void loadsStructuredOptionsWithoutRequiringLegacyCron() throws Exception {
        var row = queryRow(101, true);
        String json = """
                {"dayOfMonth":{"mode":"ALL"},"hour":{"mode":"EVERY","every":3},
                 "minute":{"mode":"VALUES","values":[0]},"weekday":{"mode":"RANGE","from":1,"to":5},
                 "month":{"mode":"ALL"}}
                """;
        when(row.getString("schedule_options")).thenReturn(json);
        when(row.getString("cron_schedule")).thenReturn(null);
        authorizedRow(101, row);
        var query = catalog.authorized("alice", 101);
        assertEquals(QuerySchedule.fromJson(json), query.schedule());
        assertEquals(query.schedule(), query.card().schedule());
        assertEquals("0 0 0/3 * * ?", query.effectiveCron());
        assertTrue(query.parameters().isEmpty());
    }

    @Test
    void scheduledExecutionRechecksAllEligibilityFiltersById() {
        assertTrue(catalog.scheduledQuery(101).isEmpty());
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), eq(101L));
        assertTrue(sql.getValue().contains("q.enabled and d.enabled and q.scheduled"));
        assertFalse(sql.getValue().contains("allow_email"));
        assertTrue(sql.getValue().contains("q.schedule_options is not null or"));
        assertTrue(sql.getValue().contains("and q.id = ?"));
    }

    @Test
    void inaccessibleQueriesAreNotLoadedOrExecuted() {
        var exception = assertThrows(ResponseStatusException.class, () -> catalog.authorized("alice", 999));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(jdbc).query(contains("and q.id = ?"), any(RowMapper.class), eq("alice"), eq(999L));
        verifyNoMoreInteractions(jdbc);
    }
}
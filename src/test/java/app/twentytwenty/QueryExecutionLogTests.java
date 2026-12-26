package app.twentytwenty;

import static app.twentytwenty.QueryExecutionLog.ExecutionType.*;
import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

class QueryExecutionLogTests {
    private final DataSource primary = mock(DataSource.class);
    private final Connection catalogConnection = mock(Connection.class);
    private final JdbcTemplate jdbc = spy(new JdbcTemplate(primary));
    private final SecondaryDatabases databases = mock(SecondaryDatabases.class);
    private final DataSource secondary = mock(DataSource.class);
    private final Connection reportConnection = mock(Connection.class);
    private final PreparedStatement queryStatement = mock(PreparedStatement.class);
    private QueryExecutionLog executions;
    private QueryService service;

    private SavedQuery query(long id) {
        return new SavedQuery(id, 1, "Accounting", "accounting", "Audit report", "", "select 1",
                new Actions(true, true, true, true), true, "0 0 8 * * ?", 100,
                "reports@example.com", "Daily", List.of());
    }

    @BeforeEach
    void setup() throws Exception {
        when(primary.getConnection()).thenReturn(catalogConnection);
        when(catalogConnection.getAutoCommit()).thenReturn(true);
        doReturn(71L).when(jdbc).queryForObject(anyString(), eq(Long.class), any(Object[].class));
        doReturn(17L).when(jdbc).queryForObject(contains("app_user"), eq(Long.class), eq("alice"));
        doReturn(1).when(jdbc).update(anyString(), any(Object[].class));
        executions = new QueryExecutionLog(jdbc);
        service = new QueryService(mock(CatalogRepository.class), new ParameterValidator(), databases,
                new AppProperties(10, 30, "demo", ""), executions);

        when(databases.get("accounting")).thenReturn(secondary);
        when(secondary.getConnection()).thenReturn(reportConnection);
        var metadata = mock(java.sql.DatabaseMetaData.class);
        when(reportConnection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(reportConnection.getAutoCommit()).thenReturn(true);
        when(reportConnection.createStatement()).thenReturn(mock(Statement.class));
        when(reportConnection.prepareStatement("select set_config('statement_timeout', ?, true)"))
                .thenReturn(mock(PreparedStatement.class));
        when(reportConnection.prepareStatement("select 1")).thenReturn(queryStatement);
        var resultSet = mock(ResultSet.class);
        var resultMetadata = mock(ResultSetMetaData.class);
        when(queryStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.getMetaData()).thenReturn(resultMetadata);
        when(resultMetadata.getColumnCount()).thenReturn(1);
        when(resultMetadata.getColumnLabel(1)).thenReturn("amount");
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getObject(1)).thenReturn(42);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("alice", null, List.of()));
    }

    @AfterEach
    void clearAuthentication() { SecurityContextHolder.clearContext(); }

    @ParameterizedTest
    @EnumSource(Action.class)
    void commitsStartBeforeDatabaseAccessAndSuccessAfterReportCommit(Action action) throws Exception {
        var result = service.execute(query(101), action, Map.of());
        assertEquals(List.of(List.of(42)), result.rows());

        var order = inOrder(jdbc, catalogConnection, databases, reportConnection);
        order.verify(jdbc).queryForObject(contains("app_user"), eq(Long.class), eq("alice"));
        order.verify(jdbc).queryForObject(contains("database_id, action, user_id"), eq(Long.class), eq(101L),
                eq("Audit report"), eq(1L), eq(action.name()), eq(17L), eq("INTERACTIVE"));
        order.verify(catalogConnection).commit();
        order.verify(databases).get("accounting");
        order.verify(reportConnection).commit();
        order.verify(jdbc).update(contains("status = 'IN_PROGRESS'"), eq("SUCCESSFUL"), isNull(), eq(71L));
        order.verify(catalogConnection).commit();
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void rollsBackFailedReportBeforeCommittingItsFailureRecord(Action action) throws Exception {
        when(queryStatement.executeQuery()).thenThrow(new SQLException("private parameter values", "42000"));
        var failure = assertThrows(DataAccessException.class, () -> service.execute(query(101), action, Map.of()));
        var order = inOrder(catalogConnection, reportConnection, jdbc);
        order.verify(catalogConnection).commit();
        order.verify(reportConnection).rollback();
        order.verify(jdbc).update(anyString(), eq("FAILED"), eq(failure.getClass().getName()), eq(71L));
        order.verify(catalogConnection).commit();
    }

    @Test
    void scheduledExecutionHasNoUserWithoutBrowserAuthentication() {
        SecurityContextHolder.clearContext();
        service.executeScheduled(query(101));
        verify(jdbc).queryForObject(anyString(), eq(Long.class), eq(101L), eq("Audit report"),
                eq(1L), eq("EMAIL"), isNull(), eq("SCHEDULED"));
        verify(jdbc, never()).queryForObject(contains("app_user"), eq(Long.class), any(Object[].class));
        verify(jdbc).update(anyString(), eq("SUCCESSFUL"), isNull(), eq(71L));
    }

    @Test
    void scheduledExecutionDoesNotUseAnExistingBrowserUser() {
        service.executeScheduled(query(101));
        verify(jdbc).queryForObject(anyString(), eq(Long.class), eq(101L), eq("Audit report"),
                eq(1L), eq("EMAIL"), isNull(), eq("SCHEDULED"));
        verify(jdbc, never()).queryForObject(contains("app_user"), eq(Long.class), any(Object[].class));
    }

    @Test
    void scheduledFailureIsRecordedWithoutChangingTheOriginalException() {
        SecurityContextHolder.clearContext();
        var failure = new IllegalStateException("private connection details");
        when(databases.get("accounting")).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.executeScheduled(query(101))));
        verify(jdbc).update(anyString(), eq("FAILED"), eq(failure.getClass().getName()), eq(71L));
    }

    @Test
    void draftPreviewsHaveNullQueryIdAndRetainTheAuthorIdAndTitle() {
        service.execute(query(0), Action.PREVIEW, Map.of());
        verify(jdbc).queryForObject(anyString(), eq(Long.class), isNull(), eq("Audit report"),
                eq(1L), eq("PREVIEW"), eq(17L), eq("INTERACTIVE"));
    }

    @Test
    void validationFailuresAreLoggedBeforeOpeningAReportConnection() {
        assertThrows(ParameterValidator.InvalidParameters.class,
                () -> service.execute(query(101), Action.CSV, Map.of("unknown", "private value")));
        verify(jdbc).update(anyString(), eq("FAILED"), eq(ParameterValidator.InvalidParameters.class.getName()), eq(71L));
        verifyNoInteractions(databases);
    }

    @Test
    void refusesToExecuteIfTheInitialRecordCannotCommit() throws Exception {
        var failure = new DataAccessResourceFailureException("catalog unavailable");
        doThrow(failure).when(jdbc).queryForObject(anyString(), eq(Long.class), any(Object[].class));
        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.execute(query(101), Action.PREVIEW, Map.of())));
        verify(catalogConnection).rollback();
        verify(catalogConnection, never()).commit();
        verifyNoInteractions(databases);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void interruptedExecutionRetainsTheCommittedStartWithoutAFinalOutcome() throws Exception {
        // Simulate execution leaving the normal completion/error path, as with abrupt termination.
        var interrupted = new AssertionError("execution did not return");
        when(databases.get("accounting")).thenThrow(interrupted);
        assertSame(interrupted, assertThrows(AssertionError.class,
                () -> service.execute(query(101), Action.PREVIEW, Map.of())));
        verify(catalogConnection).commit();
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void completionLogOutageDoesNotRetryASuccessfulQuery() throws Exception {
        doThrow(new DataAccessResourceFailureException("catalog unavailable"))
                .when(jdbc).update(anyString(), any(Object[].class));
        assertEquals(List.of(List.of(42)), service.execute(query(101), Action.PREVIEW, Map.of()).rows());
        verify(queryStatement, times(1)).executeQuery();
        verify(catalogConnection).commit();
        verify(catalogConnection).rollback();
    }

    @Test
    void completionLogOutageDoesNotMaskTheOriginalQueryFailure() throws Exception {
        var failure = new IllegalStateException("original failure");
        when(databases.get("accounting")).thenThrow(failure);
        doThrow(new DataAccessResourceFailureException("catalog unavailable"))
                .when(jdbc).update(anyString(), any(Object[].class));
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> service.execute(query(101), Action.PREVIEW, Map.of())));
        verify(catalogConnection).commit();
        verify(catalogConnection).rollback();
    }

    @Test
    void interactiveExecutionsRequireAnAuthenticatedUser() {
        SecurityContextHolder.clearContext();
        assertThrows(IllegalStateException.class, () -> service.execute(query(101), Action.PREVIEW, Map.of()));
        verify(jdbc, never()).queryForObject(anyString(), eq(Long.class), any(Object[].class));
        verifyNoInteractions(databases);
    }

    @Test
    void refusesInteractiveExecutionIfTheUserNoLongerExists() throws Exception {
        doThrow(new EmptyResultDataAccessException(1)).when(jdbc)
                .queryForObject(contains("app_user"), eq(Long.class), eq("alice"));
        assertThrows(EmptyResultDataAccessException.class,
                () -> service.execute(query(101), Action.PREVIEW, Map.of()));
        verify(jdbc, never()).queryForObject(contains("query_execution_log"), eq(Long.class), any(Object[].class));
        verify(catalogConnection).rollback();
        verify(catalogConnection, never()).commit();
        verifyNoInteractions(databases);
    }

    @Test
    void startCommitsIndependentlyOfAnOuterReadOnlyTransactionThatRollsBack() throws Exception {
        var outerConnection = mock(Connection.class);
        when(outerConnection.getAutoCommit()).thenReturn(true);
        when(primary.getConnection()).thenReturn(outerConnection, catalogConnection);
        var outer = new TransactionTemplate(new DataSourceTransactionManager(primary));
        outer.setReadOnly(true);
        assertThrows(IllegalStateException.class, () -> outer.execute(status -> {
            assertEquals(71L, executions.start(query(101), Action.PREVIEW, INTERACTIVE));
            var holder = (ConnectionHolder) TransactionSynchronizationManager.getResource(primary);
            assertNotNull(holder);
            assertSame(outerConnection, holder.getConnection());
            throw new IllegalStateException("roll back outer transaction");
        }));
        verify(catalogConnection).commit();
        verify(catalogConnection, never()).rollback();
        verify(catalogConnection, never()).setReadOnly(true);
        verify(outerConnection).rollback();
    }
}
package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.server.ResponseStatusException;

class ApplicationTests {
    private final ParameterValidator validator = new ParameterValidator();
    private final ExportService exports = new ExportService();
    private final QueryExecutionLog executions = mock(QueryExecutionLog.class);

    private Parameter parameter(String name, ParameterType type, boolean required) {
        return new Parameter(1, name, name, type, required, null, null, null, null);
    }

    private SavedQuery query(String sql, Actions actions, List<Parameter> parameters) {
        return new SavedQuery(101, 1, "Accounting", "accounting", "Test", "Test", sql,
                actions, false, null, 1, "reports@example.com", "Test", parameters);
    }

    @Test
    void bindsAllSupportedTypesAndTypedOptionalNulls() {
        var rules = List.of(parameter("text", ParameterType.STRING, true),
                parameter("number", ParameterType.NUMERIC, true), parameter("date", ParameterType.DATE, true),
                parameter("time", ParameterType.DATETIME, true), parameter("optional", ParameterType.NUMERIC, false));
        var result = validator.validate(rules, Map.of("text", "O'Reilly", "number", "123.45",
                "date", "2026-12-20", "time", "2026-12-20T12:30:00"));
        assertEquals("O'Reilly", result.getValue("text"));
        assertEquals(new BigDecimal("123.45"), result.getValue("number"));
        assertEquals(LocalDate.of(2026, 12, 20), result.getValue("date"));
        assertEquals(LocalDateTime.of(2026, 12, 20, 12, 30), result.getValue("time"));
        assertNull(result.getValue("optional"));
        assertEquals(Types.NUMERIC, result.getSqlType("optional"));
    }

    @Test
    void rejectsMissingUnknownMalformedAndOutOfRangeValues() {
        var numeric = new Parameter(1, "amount", "Amount", ParameterType.NUMERIC, true,
                null, 10, BigDecimal.ZERO, BigDecimal.TEN);
        var format = new Parameter(2, "code", "Code", ParameterType.STRING, true,
                "^[A-Z]+$", 3, null, null);
        var rules = List.of(numeric, format, parameter("date", ParameterType.DATE, true));
        var errors = assertThrows(ParameterValidator.InvalidParameters.class, () -> validator.validate(rules,
                Map.of("amount", "-1", "code", "bad!", "date", "2026-02-30", "unknown", "x"))).errors();
        assertEquals(4, errors.size());
        assertTrue(errors.containsKey("amount"));
        assertTrue(errors.containsKey("date"));
        assertThrows(ParameterValidator.InvalidParameters.class, () -> validator.validate(rules, null));
        assertThrows(ParameterValidator.InvalidParameters.class, () -> validator.validate(List.of(numeric), Map.of("amount", "11")));
        assertThrows(ParameterValidator.InvalidParameters.class, () -> validator.validate(List.of(numeric), Map.of("amount", "NaN")));
    }

    @Test
    void treatsInjectionLikeStringsAsLiteralData() {
        String payload = "' OR 1=1; DROP TABLE account; --";
        var bindings = validator.validate(List.of(parameter("name", ParameterType.STRING, true)), Map.of("name", payload));
        assertEquals(payload, bindings.getValue("name"));
        assertEquals(Types.VARCHAR, bindings.getSqlType("name"));
    }

    @Test
    void authorizesPreviewAndDownloadsButRejectsEmailForInteractiveQueries() {
        var catalog = mock(CatalogRepository.class);
        var databases = mock(SecondaryDatabases.class);
        var service = new QueryService(catalog, validator, databases, new AppProperties(10, 30, "demo", ""), executions);
        when(catalog.authorized("alice", 101)).thenReturn(query("select 1", new Actions(false, false, false, true), List.of()));
        for (var action : List.of(Action.PREVIEW, Action.CSV, Action.XLSX))
            assertEquals(101, service.authorize("alice", 101, action).id());
        var exception = assertThrows(ResponseStatusException.class, () -> service.authorize("alice", 101, Action.EMAIL));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        when(catalog.authorized("bob", 101)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        for (var action : Action.values())
            assertThrows(ResponseStatusException.class, () -> service.authorize("bob", 101, action));
        verifyNoInteractions(databases);
    }

    @Test
    void scheduledQueriesAllowAllActionsAndRejectSubmittedParameters() {
        var catalog = mock(CatalogRepository.class);
        var databases = mock(SecondaryDatabases.class);
        var service = new QueryService(catalog, validator, databases,
                new AppProperties(10, 30, "demo", ""), executions);
        var scheduled = new SavedQuery(101, 1, "Accounting", "accounting", "Balances", "Balances", "select 1",
                new Actions(false, false, false, false), true, "0 0 8 * * ?", 100, "reports@example.com", "Daily", List.of());
        when(catalog.authorized("alice", 101)).thenReturn(scheduled);

        for (var action : Action.values()) {
            assertSame(scheduled, service.authorize("alice", 101, action));
            var exception = assertThrows(ParameterValidator.InvalidParameters.class,
                    () -> service.execute(scheduled, action, Map.of("amount", "10")));
            assertTrue(exception.errors().containsKey("amount"));
        }
        verifyNoInteractions(databases);
    }

    @Test
    void actionMetadataIsDerivedEvenWhenLegacyFlagsAreMissingOrContradictory() {
        for (boolean scheduled : List.of(false, true)) {
            var expected = new Actions(true, true, true, scheduled);
            for (Actions legacy : Arrays.asList(null, new Actions(false, false, false, !scheduled))) {
                var saved = new SavedQuery(101, 1, "Accounting", "accounting", "Test", "", "select 1",
                        legacy, scheduled, null, 100, "reports@example.com", null, List.of());
                var card = new QueryCard(101, "Test", "", legacy, scheduled, null, List.of());
                assertEquals(expected, saved.actions());
                assertEquals(expected, saved.card().actions());
                assertEquals(expected, card.actions());
                assertEquals(scheduled, saved.permits(Action.EMAIL));
            }
        }
    }

    @Test
    void validatesBeforeOpeningAConnectionAndRejectsWriteSql() {
        var databases = mock(SecondaryDatabases.class);
        var service = new QueryService(mock(CatalogRepository.class), validator, databases,
                new AppProperties(10, 30, "demo", ""), executions);
        var actions = new Actions(true, true, true, true);
        assertThrows(ParameterValidator.InvalidParameters.class, () -> service.execute(
                query("select :name", actions, List.of(parameter("name", ParameterType.STRING, true))), Action.PREVIEW, Map.of()));
        assertThrows(ResponseStatusException.class, () -> service.execute(query("delete from account", actions, List.of()), Action.CSV, Map.of()));
        verifyNoInteractions(databases);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PostgreSQL", "Other JDBC database"})
    void executesPreparedBindingsInReadOnlyTransactionAndDetectsTruncation(String product) throws Exception {
        String payload = "' OR 1=1 --";
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var transactionStatement = mock(Statement.class);
        var timeoutStatement = mock(PreparedStatement.class);
        var queryStatement = mock(PreparedStatement.class);
        var resultSet = mock(ResultSet.class);
        var metadata = mock(ResultSetMetaData.class);
        when(source.getConnection()).thenReturn(connection);
        var databaseMetadata = mock(java.sql.DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(databaseMetadata);
        when(databaseMetadata.getDatabaseProductName()).thenReturn(product);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.createStatement()).thenReturn(transactionStatement);
        when(connection.prepareStatement("select set_config('statement_timeout', ?, true)")).thenReturn(timeoutStatement);
        when(connection.prepareStatement("select ? as value, null as optional")).thenReturn(queryStatement);
        when(queryStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(2);
        when(metadata.getColumnLabel(1)).thenReturn("value");
        when(metadata.getColumnLabel(2)).thenReturn("optional");
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getObject(1)).thenReturn(payload);
        var databases = mock(SecondaryDatabases.class);
        when(databases.get("accounting")).thenReturn(source);
        var service = new QueryService(mock(CatalogRepository.class), validator, databases,
                new AppProperties(10, 30, "demo", ""), executions);
        var result = service.execute(query("select :name as value, null as optional", new Actions(true, true, true, true),
                List.of(parameter("name", ParameterType.STRING, true))), Action.PREVIEW, Map.of("name", payload));
        assertEquals(List.of("value", "optional"), result.columns());
        assertEquals(1, result.rows().size());
        assertEquals(payload, result.rows().getFirst().getFirst());
        assertNull(result.rows().getFirst().get(1));
        assertTrue(result.truncated());
        verify(queryStatement).setString(1, payload);
        verify(queryStatement).setMaxRows(2);
        verify(queryStatement).setQueryTimeout(anyInt());
        verify(connection).setReadOnly(true);
        if (product.equals("PostgreSQL")) {
            verify(transactionStatement).executeUpdate("SET TRANSACTION READ ONLY");
            verify(timeoutStatement).execute();
        } else {
            verifyNoInteractions(transactionStatement, timeoutStatement);
        }
        verify(connection).commit();
    }

    @Test
    void csvEscapesQuotesNullsNewlinesAndSpreadsheetFormulas() {
        var result = new Result(List.of("name", "number", "empty"),
                List.of(Arrays.asList("=SUM(1,2)", -42, null), Arrays.asList("a,\"b\"\nc", 12, " @danger")), false);
        String csv = new String(exports.csv(result), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF\"name\",\"number\",\"empty\"\r\n"));
        assertTrue(csv.contains("\"'=SUM(1,2)\",\"-42\",\"\""));
        assertTrue(csv.contains("\"a,\"\"b\"\"\nc\""));
        assertTrue(csv.contains("\"' @danger\""));
    }

    @Test
    void fastExcelProducesAValidWorkbookAndNeverCreatesFormulas(@TempDir Path directory) throws Exception {
        var result = new Result(List.of("name", "amount", "optional"),
                List.of(Arrays.asList("=1+1", new BigDecimal("12.34"), null)), false);
        var entries = new java.util.HashMap<String, String>();
        Path file = directory.resolve("report.xlsx");
        Files.write(file, exports.xlsx(result));
        try (var zip = new ZipFile(file.toFile())) {
            var archiveEntries = zip.entries();
            while (archiveEntries.hasMoreElements()) {
                var entry = archiveEntries.nextElement();
                try (var content = zip.getInputStream(entry)) {
                    entries.put(entry.getName(), new String(content.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"));
        assertTrue(entries.containsKey("xl/workbook.xml"));
        assertTrue(entries.get("xl/workbook.xml").contains("Results"));
        assertTrue(entries.values().stream().anyMatch(xml -> xml.contains("=1+1")));
        assertFalse(entries.get("xl/worksheets/sheet1.xml").contains("<f>"));
        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("12.34"));
    }

    @Test
    void loginPersistsAuthenticationAndRotatesAnExistingSession() {
        var manager = mock(AuthenticationManager.class);
        var repository = mock(HttpSessionSecurityContextRepository.class);
        var controller = new AuthController(manager, repository);
        var request = new MockHttpServletRequest();
        String oldSession = request.getSession().getId();
        var response = new MockHttpServletResponse();
        when(manager.authenticate(any())).thenReturn(UsernamePasswordAuthenticationToken.authenticated("alice", null, List.of()));
        try {
            assertEquals("alice", controller.login(new AuthController.Login("alice", "password"), request, response).get("username"));
            assertNotEquals(oldSession, request.getSession().getId());
            verify(repository).saveContext(any(), eq(request), eq(response));
            assertEquals("alice", SecurityContextHolder.getContext().getAuthentication().getName());
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Test
    void failedLoginDoesNotCreateAnAuthenticatedSession() {
        var manager = mock(AuthenticationManager.class);
        var repository = mock(HttpSessionSecurityContextRepository.class);
        when(manager.authenticate(any())).thenThrow(new BadCredentialsException("Internal details"));
        var exception = assertThrows(ResponseStatusException.class, () -> new AuthController(manager, repository)
                .login(new AuthController.Login("alice", "wrong"), new MockHttpServletRequest(), new MockHttpServletResponse()));
        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
        assertEquals("Invalid username or password", exception.getReason());
        verifyNoInteractions(repository);
    }
}
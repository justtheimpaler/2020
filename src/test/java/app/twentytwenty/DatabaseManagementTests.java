package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Driver;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(DatabaseManagementController.class)
@Import(SecurityConfiguration.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class DatabaseManagementTests {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean SecondaryDatabases databases;
    @MockitoBean JdbcDrivers drivers;
    private ResultSet row;
    private ResultSet driverRow;
    private static final String DEFINITION = """
            {"title":"Reports","url":"jdbc:postgresql://localhost/reports",
             "username":"reader","password":"private secret","jdbcDriverId":4,"teamId":3,
             "foregroundColorId":39,"backgroundColorId":5,"accentColorId":2}
            """;

    @BeforeEach
    void setup() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), anyLong())).thenReturn(true);
        row = mock(ResultSet.class);
        driverRow = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(7L);
        when(row.getString("title")).thenReturn("Reports");
        when(row.getLong("foregroung_color_id")).thenReturn(39L);
        when(row.getLong("background_color_id")).thenReturn(5L);
        when(row.getLong("accent_color_id")).thenReturn(2L);
        when(row.getString("url")).thenReturn("jdbc:postgresql://localhost/reports");
        when(row.getString("username")).thenReturn("reader");
        when(row.getLong("team_id")).thenReturn(3L);
        when(row.getString("password")).thenReturn("existing secret");
        when(row.getLong("jdbc_driver_id")).thenReturn(4L);
        when(row.getBoolean("driver_enabled")).thenReturn(true);
        when(row.getString("driver_location")).thenReturn("postgres/postgresql.jar");
        when(row.getString("driver_class")).thenReturn("org.postgresql.Driver");
        when(row.getBoolean("enabled")).thenReturn(false);
        when(jdbc.query(contains("from \"database\" d join jdbc_driver"), any(RowMapper.class), eq(7L)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)));
        when(driverRow.getLong("id")).thenReturn(4L);
        when(driverRow.getString("database_engine")).thenReturn("PostgreSQL");
        when(driverRow.getString("driver_location")).thenReturn("postgres/postgresql.jar");
        when(driverRow.getString("driver_class")).thenReturn("org.postgresql.Driver");
        when(driverRow.getBoolean("enabled")).thenReturn(true);
        when(jdbc.query(contains("from jdbc_driver where id = ? for update"), any(RowMapper.class), eq(4L)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(driverRow, 0)));
        when(jdbc.queryForObject(startsWith("insert into \"database\""), eq(Long.class), any(Object[].class))).thenReturn(7L);
    }

    @Test
    void managementRequiresAnAdminOrAssignedMaintainerAndWritesRequireCsrf() throws Exception {
        mvc.perform(get("/api/admin/databases")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/databases/drivers")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/databases/colors")).andExpect(status().isUnauthorized());
        for (String role : List.of("USER", "MAINTAINER", "ADMIN")) {
            // Even a stale ADMIN authority must pass the live catalog role check.
            var other = user("not-an-admin").roles(role);
            mvc.perform(get("/api/admin/databases").with(other)).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/databases/drivers").with(other)).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/databases/colors").with(other)).andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/databases").with(other).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isForbidden());
            mvc.perform(put("/api/admin/databases/7").with(other).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isForbidden());
            mvc.perform(put("/api/admin/databases/7/enabled").with(other).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/admin/databases").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/databases/7/enabled").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());
        verifyNoInteractions(databases, drivers);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void maintainersCreateDatabasesInTheActiveTeamAndEditOnlyItsDatabases() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.queryForObject(contains("t.id = ?"), eq(Boolean.class), eq("boss"), eq(3L))).thenReturn(true);
        when(jdbc.queryForObject(contains("from \"database\" d join team"), eq(Boolean.class), eq("boss"), eq(7L), eq(3L))).thenReturn(true);
        when(jdbc.query(contains("from jdbc_driver where enabled"), any(RowMapper.class)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(driverRow, 0)));

        mvc.perform(get("/api/admin/databases/drivers").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].databaseEngine").value("PostgreSQL"));

        mvc.perform(post("/api/admin/databases").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION.replace(",\"teamId\":3", "")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.teamId").value(3));
        mvc.perform(put("/api/admin/databases/7").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isOk()).andExpect(jsonPath("$.teamId").value(3));
        verify(jdbc).queryForObject(startsWith("insert into \"database\""), eq(Long.class), eq(3L), anyString(), anyString(),
                anyString(), anyString(), eq(4L), eq(39L), eq(5L), eq(2L), eq("boss"));
        verify(jdbc).update(startsWith("update \"database\" set team_id"), eq(3L), anyString(), anyString(), anyString(),
                anyString(), eq(4L), eq(39L), eq(5L), eq(2L), eq("boss"), eq(7L));

        mvc.perform(post("/api/admin/databases").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION.replace("\"teamId\":3", "\"teamId\":99")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.teamId").value(3));
        verify(jdbc, times(2)).queryForObject(startsWith("insert into \"database\""), eq(Long.class), eq(3L), anyString(), anyString(),
                anyString(), anyString(), eq(4L), eq(39L), eq(5L), eq(2L), eq("boss"));
        mvc.perform(put("/api/admin/databases/7").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION.replace("\"teamId\":3", "\"teamId\":99")))
                .andExpect(status().isForbidden());
        when(jdbc.queryForObject(contains("from \"database\" d join team"), eq(Boolean.class), eq("boss"), eq(7L), eq(3L))).thenReturn(false);
        mvc.perform(put("/api/admin/databases/7/enabled").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void maintainerDatabaseRequestsRequireAnActiveTeamHeader() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        mvc.perform(get("/api/admin/databases").with(user("boss").roles("MAINTAINER")))
                .andExpect(status().isPreconditionRequired());
    }

    @Test
    void administratorsCanListInstalledDriverPathsWithoutLoadingDrivers() throws Exception {
        when(jdbc.query(contains("from jdbc_driver where enabled"), any(RowMapper.class)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(driverRow, 0)));
        mvc.perform(get("/api/admin/databases/drivers").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].databaseEngine").value("PostgreSQL"));
        verify(jdbc).query(contains("from jdbc_driver where enabled"), any(RowMapper.class));
        verifyNoInteractions(databases);
    }

    @Test
    void administratorsCanListConfiguredDatabaseColors() throws Exception {
        var color = mock(ResultSet.class);
        when(color.getLong("id")).thenReturn(39L);
        when(color.getString("rbg")).thenReturn("#455a64");
        when(color.getBoolean("light_color")).thenReturn(false);
        when(color.getBoolean("vivid_color")).thenReturn(true);
        when(jdbc.query(eq("select id, rbg, light_color, vivid_color from color order by id"), any(RowMapper.class)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(color, 0)));
        mvc.perform(get("/api/admin/databases/colors").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(39))
                .andExpect(jsonPath("$[0].rbg").value("#455a64"))
                .andExpect(jsonPath("$[0].lightColor").value(false))
                .andExpect(jsonPath("$[0].vividColor").value(true));
    }

    @Test
    void driverListingCanBeEmpty() throws Exception {
        when(jdbc.query(contains("from jdbc_driver where enabled"), any(RowMapper.class))).thenReturn(List.of());
        mvc.perform(get("/api/admin/databases/drivers").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void createsDisabledWithoutLoadingADriverAndNeverReturnsPassword() throws Exception {
        mvc.perform(post("/api/admin/databases").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.foregroundColorId").value(39))
                .andExpect(jsonPath("$.backgroundColorId").value(5))
                .andExpect(jsonPath("$.accentColorId").value(2));
        verify(jdbc).queryForObject(startsWith("insert into \"database\""), eq(Long.class), eq(3L), eq("Reports"),
                eq("jdbc:postgresql://localhost/reports"), eq("reader"), eq("private secret"), eq(4L),
                eq(39L), eq(5L), eq(2L), eq("root"));
        verifyNoInteractions(databases);
    }

    @Test
    void listDoesNotReadOrReturnPassword() throws Exception {
        when(jdbc.query(startsWith("select d.id, d.title, d.url"), any(RowMapper.class), anyBoolean(), anyString(), isNull()))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)));
        mvc.perform(get("/api/admin/databases").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("Reports"))
                .andExpect(jsonPath("$[0].teamId").value(3))
                .andExpect(jsonPath("$[0].jdbcDriverId").value(4))
                .andExpect(jsonPath("$[0].foregroundColorId").value(39))
                .andExpect(jsonPath("$[0].backgroundColorId").value(5))
                .andExpect(jsonPath("$[0].accentColorId").value(2))
                .andExpect(jsonPath("$[0].password").doesNotExist());
        verify(row, never()).getString("password");
    }

    @Test
    void enablesOnlyAfterLoadingDriverAndDisablesWithoutLoadingIt() throws Exception {
        for (boolean enabled : List.of(true, false)) {
            mvc.perform(put("/api/admin/databases/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":" + enabled + "}"))
                    .andExpect(status().isNoContent());
            verify(jdbc).update(contains("set enabled = ?"), eq(enabled), eq("root"), eq(7L));
        }
        verify(databases, times(1)).prepare(any());
        verify(databases, times(1)).checkConnection(any());
        verify(databases, times(2)).invalidate(7L);
        verify(jdbc, never()).update(contains("\"query\""), any(Object[].class));
        verify(jdbc, never()).update(contains("access"), any(Object[].class));
    }

    @Test
    void invalidDriverPreventsActivationAndDoesNotLeakItsDiagnostics() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "private secret path"))
                .when(databases).prepare(any());
        mvc.perform(put("/api/admin/databases/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.jdbcDriverId").isNotEmpty());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(databases, never()).invalidate(anyLong());
    }

    @Test
    void failedConnectionPreventsActivation() throws Exception {
        doThrow(new SecondaryDatabases.ConnectionFailure("Access denied for user 'user1'@'192.168.56.1'"))
                .when(databases).checkConnection(any());
        mvc.perform(put("/api/admin/databases/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.url").value(
                        "Unable to connect using the saved database details. Check the URL, credentials, and network access. "
                        + "Database error: Access denied for user 'user1'@'192.168.56.1'"));
        verify(jdbc, never()).update(contains("set enabled = ?"), eq(true), eq("root"), eq(7L));
        verify(databases, never()).invalidate(anyLong());
    }

    @Test
    void editRetainsPasswordWhenOmittedAndExplicitEmptyPasswordClearsIt() throws Exception {
        for (String password : List.of("null", "\"\"")) {
            String definition = DEFINITION.replace("\"private secret\"", password);
            mvc.perform(put("/api/admin/databases/7").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.password").doesNotExist());
            verify(jdbc).update(startsWith("update \"database\" set team_id"), eq(3L), eq("Reports"),
                    eq("jdbc:postgresql://localhost/reports"), eq("reader"), eq(password.equals("null") ? "existing secret" : ""),
                    eq(4L), eq(39L), eq(5L), eq(2L), eq("root"), eq(7L));
        }
        verify(databases, never()).prepare(any());
    }

    @Test
    void validatesDefinitionsStatusesAndMissingDatabase() throws Exception {
        mvc.perform(post("/api/admin/databases").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.url").isNotEmpty())
                .andExpect(jsonPath("$.errors.jdbcDriverId").isNotEmpty());
        mvc.perform(post("/api/admin/databases").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION.replace("\"foregroundColorId\":39", "\"foregroundColorId\":-1")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.foregroundColorId").isNotEmpty());
        mvc.perform(put("/api/admin/databases/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/databases/999/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsUnknownDriverReference() throws Exception {
        mvc.perform(post("/api/admin/databases").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION.replace("\"jdbcDriverId\":4", "\"jdbcDriverId\":99")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.jdbcDriverId").isNotEmpty());
        verify(jdbc, never()).queryForObject(startsWith("insert into \"database\""), eq(Long.class), any(Object[].class));
    }

    @Test
    void poolEvictionWaitsForCommitAndDoesNotRunOnRollback() {
        var controller = new DatabaseManagementController(jdbc, databases);
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            controller.status(() -> "root", 7, new DatabaseManagementController.Status(false));
            verify(databases, never()).invalidate(anyLong());
            for (var callback : org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations())
                callback.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
            verify(databases, never()).invalidate(anyLong());
        } finally { org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization(); }
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            controller.status(() -> "root", 7, new DatabaseManagementController.Status(false));
            verify(databases, never()).invalidate(anyLong());
            for (var callback : org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations())
                callback.afterCommit();
            verify(databases).invalidate(7L);
        } finally { org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization(); }
    }
}

@SuppressWarnings({"unchecked", "rawtypes"})
class SecondaryDatabasesTests {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final JdbcDrivers drivers = mock(JdbcDrivers.class);
    private final Driver driver = mock(Driver.class);
    private final ResultSet row = mock(ResultSet.class);

    @BeforeEach
    void setup() throws Exception {
        when(row.getLong("id")).thenReturn(7L);
        when(row.getString("url")).thenReturn("jdbc:postgresql://localhost/reports");
        when(row.getString("username")).thenReturn("reader");
        when(row.getString("password")).thenReturn("secret");
        when(row.getString("driver_location")).thenReturn("postgresql-42.7.15.jar");
        when(row.getString("driver_class")).thenReturn("org.postgresql.Driver");
        when(row.getBoolean("enabled")).thenReturn(true);
        when(jdbc.query(contains("where d.id = ? and d.enabled and j.enabled"), any(RowMapper.class), eq(7L)))
                .thenAnswer(invocation -> row.getBoolean("enabled")
                        ? List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)) : List.of());
        when(drivers.resolve(anyString(), anyString(), anyString())).thenReturn(driver);
    }

    @Test
    void cachedDataSourcesCannotBypassDisablingAndCanBeReenabled() throws Exception {
        var databases = new SecondaryDatabases(jdbc, drivers, new AppProperties(10, 30, "demo", ""));
        try {
            var stale = databases.get(7L);
            databases.get(7L);
            verify(drivers, times(1)).resolve(anyString(), anyString(), anyString());
            when(row.getBoolean("enabled")).thenReturn(false);
            assertThrows(ResponseStatusException.class, stale::getConnection);
            assertThrows(ResponseStatusException.class, () -> databases.get(7L));
            verifyNoInteractions(driver);
            when(row.getBoolean("enabled")).thenReturn(true);
            assertNotNull(databases.get(7L));
            verify(drivers, times(2)).resolve(anyString(), anyString(), anyString());
        } finally { databases.close(); }
    }

    @Test
    void disabledQueriesCannotExecuteThroughAnyActionOrSchedulerEvenWithStaleMetadata() throws Exception {
        var databases = new SecondaryDatabases(jdbc, drivers, new AppProperties(10, 30, "demo", ""));
        var executions = mock(QueryExecutionLog.class);
        var service = new QueryService(mock(CatalogRepository.class), new ParameterValidator(), databases,
                new AppProperties(10, 30, "demo", ""), executions);
        var query = new SavedQuery(1, 7, "Reports", "Report", "", "select 1",
                new Actions(true, true, true, true), true, "0 0 8 * * ?", 10, "reports@example.com", "Daily", List.of());
        try {
            databases.get(7L); // Populate the cache before disabling.
            when(row.getBoolean("enabled")).thenReturn(false);
            for (var action : Action.values()) assertThrows(ResponseStatusException.class,
                    () -> service.execute(query, action, Map.of()));
            assertThrows(ResponseStatusException.class, () -> service.executeScheduled(query));
            verify(executions, times(5)).failed(anyLong(), any(ResponseStatusException.class));
            verifyNoInteractions(driver);
        } finally { databases.close(); }
    }

    @Test
    void discoveryLoadsActiveDriversOnlyAndRefreshesChangedDefinitions() throws Exception {
        when(jdbc.queryForList(contains("where d.enabled and j.enabled"), eq(Long.class))).thenReturn(List.of(7L));
        var databases = new SecondaryDatabases(jdbc, drivers, new AppProperties(10, 30, "demo", ""));
        try {
            databases.discover();
            verify(drivers).resolve("postgresql-42.7.15.jar", "org.postgresql.Driver", "jdbc:postgresql://localhost/reports");
            when(row.getString("driver_location")).thenReturn("other/changed.jar");
            databases.get(7L);
            verify(drivers).resolve("other/changed.jar", "org.postgresql.Driver", "jdbc:postgresql://localhost/reports");
            when(row.getString("driver_class")).thenReturn("example.AnotherDriver");
            databases.get(7L);
            verify(drivers).resolve("other/changed.jar", "example.AnotherDriver", "jdbc:postgresql://localhost/reports");
        } finally { databases.close(); }
    }

    @Test
    void opensConnectionsWithTableCredentialsAndBoundedPostgresNetworkSettings() throws Exception {
        var connection = mock(java.sql.Connection.class);
        when(connection.isValid(anyInt())).thenReturn(true);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.isReadOnly()).thenReturn(true);
        when(connection.getTransactionIsolation()).thenReturn(java.sql.Connection.TRANSACTION_READ_COMMITTED);
        when(driver.connect(anyString(), any(java.util.Properties.class))).thenReturn(connection);
        var databases = new SecondaryDatabases(jdbc, drivers, new AppProperties(10, 30, "demo", ""));
        try {
            try (var report = databases.get(7L).getConnection()) { assertNotNull(report); }
            verify(driver, atLeastOnce()).connect(eq("jdbc:postgresql://localhost/reports"), argThat(settings ->
                    settings.getProperty("user").equals("reader") && settings.getProperty("password").equals("secret")
                    && settings.getProperty("connectTimeout").equals("5") && settings.getProperty("socketTimeout").equals("35")));
        } finally { databases.close(); }
        verify(connection, atLeastOnce()).close();
    }

    @Test
    void prepareChecksAndClosesDatabaseConnection() throws Exception {
        var connection = mock(java.sql.Connection.class);
        when(driver.connect(anyString(), any(java.util.Properties.class))).thenReturn(connection);
        var databases = new SecondaryDatabases(jdbc, drivers, new AppProperties(10, 30, "demo", ""));
        databases.checkConnection(new SecondaryDatabases.Definition(7L, "jdbc:postgresql://localhost/reports",
                "reader", "secret", "postgresql-42.7.15.jar", "org.postgresql.Driver"));
        verify(driver).connect(eq("jdbc:postgresql://localhost/reports"), argThat(settings ->
                settings.getProperty("user").equals("reader") && settings.getProperty("password").equals("secret")
                && settings.getProperty("connectTimeout").equals("5")));
        verify(connection).close();
    }

    @Test
    void prepareReportsConnectionFailuresWithoutLeakingDriverDetails() throws Exception {
        var wrapped = new java.sql.SQLException("Connection is not available, request timed out",
                new java.sql.SQLException("Access denied for user 'reader'@'192.168.56.1'; password=secret"));
        when(driver.connect(anyString(), any(java.util.Properties.class))).thenThrow(wrapped);
        var databases = new SecondaryDatabases(jdbc, drivers, new AppProperties(10, 30, "demo", ""));
        var failure = assertThrows(SecondaryDatabases.ConnectionFailure.class, () -> databases.checkConnection(
                new SecondaryDatabases.Definition(7L, "jdbc:postgresql://localhost/reports",
                        "reader", "secret", "postgresql-42.7.15.jar", "org.postgresql.Driver")));
        assertEquals("Access denied for user 'reader'@'192.168.56.1'; password=[redacted]", failure.databaseMessage());
    }
}

class JdbcDriversTests {
    @Test
    void listsSortedRelativeJarPathsRecursivelyWithoutLoadingThem(@TempDir Path temp) throws Exception {
        var lib = Files.createDirectories(temp.resolve("lib"));
        var postgres = Files.createDirectories(lib.resolve("postgres"));
        var nested = Files.createDirectories(lib.resolve("vendor/nested"));
        var jar = Files.writeString(postgres.resolve("driver.jar"), "not loaded during discovery");
        Files.writeString(nested.resolve("driver.jar"), "not loaded during discovery");
        Files.writeString(lib.resolve("z.jar"), "not loaded during discovery");
        Files.writeString(lib.resolve("notes.txt"), "not a JAR");
        Files.writeString(lib.resolve("invalid#name.jar"), "invalid driver path");
        Files.createDirectories(lib.resolve("directory.jar"));
        Files.createSymbolicLink(lib.resolve("alias.jar"), jar);
        Files.createSymbolicLink(lib.resolve("broken.jar"), lib.resolve("missing.jar"));
        var external = Files.writeString(temp.resolve("outside.jar"), "outside lib");
        Files.createSymbolicLink(lib.resolve("escape.jar"), external);
        Files.createSymbolicLink(lib.resolve("escape-directory"), temp);
        var drivers = new JdbcDrivers(lib);
        assertEquals(List.of("alias.jar", "postgres/driver.jar", "vendor/nested/driver.jar", "z.jar"), drivers.availableLocations());
    }

    @Test
    void emptyOrMissingLibraryIsEmptyAndNewJarsAppearOnRefresh(@TempDir Path temp) throws Exception {
        var lib = temp.resolve("lib");
        var drivers = new JdbcDrivers(lib);
        assertEquals(List.of(), drivers.availableLocations());
        Files.createDirectories(lib);
        assertEquals(List.of(), drivers.availableLocations());
        Files.writeString(lib.resolve("added.jar"), "not loaded during discovery");
        assertEquals(List.of("added.jar"), drivers.availableLocations());
        Files.delete(lib.resolve("added.jar"));
        assertEquals(List.of(), drivers.availableLocations());
    }

    @Test
    void listingFailuresDoNotExposeFilesystemDetails(@TempDir Path temp) throws Exception {
        var lib = temp.resolve("private-library");
        Files.createSymbolicLink(lib, lib);
        var failure = assertThrows(ResponseStatusException.class, () -> new JdbcDrivers(lib).availableLocations());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failure.getStatusCode());
        assertEquals("Unable to list JDBC driver JARs under lib", failure.getReason());
    }

    @Test
    void nestedJarAndInternalSymlinksReuseOneDriverUnderConcurrentAccess(@TempDir Path temp) throws Exception {
        var lib = Files.createDirectories(temp.resolve("lib"));
        var directory = Files.createDirectories(lib.resolve("postgres"));
        var jar = Files.copy(postgresJar(), directory.resolve("driver.jar"));
        Files.createSymbolicLink(lib.resolve("alias.jar"), jar);
        var drivers = new JdbcDrivers(lib);
        try {
            var driver = drivers.resolve("postgres/driver.jar", "org.postgresql.Driver", "jdbc:postgresql://localhost/one");
            assertNotSame(org.postgresql.Driver.class, driver.getClass()); // Never substitute the bundled driver.
            assertTrue(driver.getClass().getProtectionDomain().getCodeSource().getLocation().toURI().equals(jar.toUri()));
            assertTrue(java.util.stream.IntStream.range(0, 20).parallel().mapToObj(index -> drivers.resolve(
                    index % 2 == 0 ? "alias.jar" : "postgres/driver.jar", "org.postgresql.Driver", "jdbc:postgresql://localhost/two"))
                    .allMatch(instance -> instance == driver));
            assertThrows(ResponseStatusException.class, () -> drivers.resolve("postgres/driver.jar", "org.postgresql.Driver", "jdbc:unsupported:database"));
            for (String name : List.of("java.lang.String", "missing.Driver", "com.mysql.cj.jdbc.Driver", ""))
                assertThrows(ResponseStatusException.class, () -> drivers.resolve("postgres/driver.jar", name, "jdbc:postgresql://localhost/one"));
        } finally { drivers.close(); }
    }

    @Test
    void rejectsAbsoluteClasspathTraversalAndSymlinkEscapes(@TempDir Path temp) throws Exception {
        var lib = Files.createDirectories(temp.resolve("lib"));
        var outside = Files.createDirectories(temp.resolve("lib-sibling"));
        var external = Files.copy(postgresJar(), outside.resolve("driver.jar"));
        Files.createSymbolicLink(lib.resolve("escape.jar"), external);
        Files.createSymbolicLink(lib.resolve("escape-directory"), outside);
        var drivers = new JdbcDrivers(lib);
        try {
            for (String location : List.of(external.toString(), "classpath:org.postgresql.Driver", "../lib-sibling/driver.jar",
                    "folder/../../lib-sibling/driver.jar", "folder/../driver.jar", "./driver.jar", "folder//driver.jar",
                    "folder\\driver.jar", "C:/driver.jar", "https://example.com/driver.jar", "driver.jar?query", "driver.jar#fragment",
                    "escape.jar", "escape-directory/driver.jar", "missing.jar", ""))
                assertThrows(ResponseStatusException.class, () -> drivers.resolve(location, "org.postgresql.Driver", "jdbc:postgresql://localhost/one"), location);
            assertThrows(ResponseStatusException.class, () -> drivers.resolve(null, "org.postgresql.Driver", "jdbc:postgresql://localhost/one"));
        } finally { drivers.close(); }
    }

    @Test
    void loadsTheConfiguredClassWithoutAServiceDescriptorAndReusesTheJarLoader(@TempDir Path temp) throws Exception {
        var lib = Files.createDirectories(temp.resolve("lib"));
        var jar = externalJar(temp, lib.resolve("external.jar"), null);
        var empty = lib.resolve("empty.jar");
        try (var output = new java.util.jar.JarOutputStream(Files.newOutputStream(empty))) { }
        var drivers = new JdbcDrivers(lib);
        try {
            drivers.validate("external.jar", "ExternalDriver");
            var driver = drivers.resolve("external.jar", "ExternalDriver", "jdbc:postgresql://localhost/one");
            assertEquals("ExternalDriver", driver.getClass().getName());
            assertNotSame(getClass().getClassLoader(), driver.getClass().getClassLoader());
            Files.createSymbolicLink(lib.resolve("alias.jar"), jar);
            assertSame(driver, drivers.resolve("alias.jar", "ExternalDriver", "jdbc:postgresql://localhost/two"));
            var alternate = drivers.resolve("external.jar", "ExternalDriver$Alternate", "jdbc:postgresql://localhost/two");
            assertNotSame(driver, alternate);
            assertSame(driver.getClass().getClassLoader(), alternate.getClass().getClassLoader());
            assertThrows(ResponseStatusException.class, () -> drivers.resolve("empty.jar", "ExternalDriver", "jdbc:postgresql://localhost/one"));
            assertThrows(ResponseStatusException.class, () -> drivers.validate("external.jar", "missing.Driver"));
        } finally { drivers.close(); }
    }

    @Test
    void rejectsManifestDependenciesOutsideLib(@TempDir Path temp) throws Exception {
        var lib = Files.createDirectories(temp.resolve("lib"));
        for (String dependency : List.of("../outside.jar", "https://example.com/driver.jar", "file:/tmp/driver.jar", "%2e%2e/outside.jar")) {
            externalJar(temp, lib.resolve("external.jar"), dependency);
            var drivers = new JdbcDrivers(lib);
            try {
                assertThrows(ResponseStatusException.class, () -> drivers.resolve("external.jar", "ExternalDriver", "jdbc:postgresql://localhost/one"));
            } finally { drivers.close(); }
        }
    }

    @Test
    void allowsLocalJarIndexesButRejectsEscapingIndexReferences(@TempDir Path temp) throws Exception {
        var lib = Files.createDirectories(temp.resolve("lib"));
        externalJar(temp, lib.resolve("external.jar"), null, "external.jar");
        var drivers = new JdbcDrivers(lib);
        try {
            assertEquals("ExternalDriver", drivers.resolve("external.jar", "ExternalDriver", "jdbc:postgresql://localhost/one").getClass().getName());
        } finally { drivers.close(); }
        Files.createSymbolicLink(lib.resolve("escape.jar"), externalJar(temp, temp.resolve("outside.jar"), null));
        for (String reference : List.of("../outside.jar", "https://example.com/driver.jar", "file:/tmp/driver.jar", "escape.jar")) {
            externalJar(temp, lib.resolve("external.jar"), null, reference);
            drivers = new JdbcDrivers(lib);
            var resolver = drivers;
            try {
                assertThrows(ResponseStatusException.class, () -> resolver.resolve("external.jar", "ExternalDriver", "jdbc:postgresql://localhost/one"));
            } finally { drivers.close(); }
        }
    }

    @Test
    void loadsTheInstalledMySqlDriverWithItsRealIndex(@TempDir Path temp) throws Exception {
        var mysql = Path.of("lib/mysql-connector-java-8.0.28.jar");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(mysql), "Optional operator-installed MySQL JAR is absent");
        var lib = Files.createDirectories(temp.resolve("lib"));
        Files.copy(mysql, lib.resolve(mysql.getFileName()));
        var drivers = new JdbcDrivers(lib);
        try {
            var driver = drivers.resolve(mysql.getFileName().toString(), "com.mysql.cj.jdbc.Driver", "jdbc:mysql://localhost/reports");
            assertEquals("com.mysql.cj.jdbc.Driver", driver.getClass().getName());
            assertEquals(8, driver.getMajorVersion());
            assertSame(driver, drivers.resolve(mysql.getFileName().toString(), "com.mysql.cj.jdbc.Driver", "jdbc:mysql://localhost/other"));
            assertThrows(ResponseStatusException.class, () -> drivers.resolve(mysql.getFileName().toString(), "org.postgresql.Driver", "jdbc:mysql://localhost/reports"));
        } finally { drivers.close(); }
    }

    private Path postgresJar() throws Exception {
        return Path.of(org.postgresql.Driver.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    private Path externalJar(Path temp, Path jar, String dependencies) throws Exception {
        return externalJar(temp, jar, dependencies, null);
    }

    private Path externalJar(Path temp, Path jar, String dependencies, String indexedJar) throws Exception {
        var source = temp.resolve("ExternalDriver.java");
        Files.writeString(source, "public class ExternalDriver extends org.postgresql.Driver { public ExternalDriver() {} "
                + "public static class Alternate extends org.postgresql.Driver { public Alternate() {} } }");
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-classpath", postgresJar().toString(), "-d", temp.toString(), source.toString()));
        var manifest = new java.util.jar.Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        if (dependencies != null) manifest.getMainAttributes().putValue("Class-Path", dependencies);
        try (var output = new java.util.jar.JarOutputStream(Files.newOutputStream(jar), manifest)) {
            output.putNextEntry(new java.util.jar.JarEntry("ExternalDriver.class"));
            output.write(Files.readAllBytes(temp.resolve("ExternalDriver.class")));
            output.closeEntry();
            output.putNextEntry(new java.util.jar.JarEntry("ExternalDriver$Alternate.class"));
            output.write(Files.readAllBytes(temp.resolve("ExternalDriver$Alternate.class")));
            output.closeEntry();
            if (indexedJar != null) {
                output.putNextEntry(new java.util.jar.JarEntry("META-INF/INDEX.LIST"));
                output.write(("JarIndex-Version: 1.0\n\n" + indexedJar + "\nExternalDriver.class\n\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return jar;
    }
}
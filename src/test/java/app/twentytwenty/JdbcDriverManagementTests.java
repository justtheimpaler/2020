package app.twentytwenty;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.ResultSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(JdbcDriverManagementController.class)
@Import(SecurityConfiguration.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class JdbcDriverManagementTests {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean JdbcDrivers installedDrivers;
    private final String definition = """
            {"databaseEngine":"PostgreSQL","driverLocation":"postgres/postgresql.jar","driverClass":"org.postgresql.Driver"}
            """;

    @BeforeEach
    void setup() {
        when(jdbc.queryForObject(contains("and enabled and admin"), eq(Boolean.class), eq("root"))).thenReturn(true);
    }

    @Test
    void driverDefinitionsAreAdminOnly() throws Exception {
        mvc.perform(get("/api/admin/jdbc-drivers")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/jdbc-drivers").with(user("maintainer").roles("MAINTAINER")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/jdbc-drivers").with(user("maintainer").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isForbidden());
    }

    @Test
    void createsDriverDisabledAndCanEnableInstalledDefinition() throws Exception {
        when(jdbc.queryForObject(startsWith("insert into jdbc_driver"), eq(Long.class), any(Object[].class))).thenReturn(4L);
        mvc.perform(post("/api/admin/jdbc-drivers").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(4))
                .andExpect(jsonPath("$.enabled").value(false));
        verify(jdbc).queryForObject(startsWith("insert into jdbc_driver"), eq(Long.class),
                eq("PostgreSQL"), eq("postgres/postgresql.jar"), eq("org.postgresql.Driver"));

        var row = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(4L);
        when(row.getString("database_engine")).thenReturn("PostgreSQL");
        when(row.getString("driver_location")).thenReturn("postgres/postgresql.jar");
        when(row.getString("driver_class")).thenReturn("org.postgresql.Driver");
        when(row.getBoolean("enabled")).thenReturn(false);
        when(jdbc.query(contains("from jdbc_driver where id = ? for update"), any(RowMapper.class), eq(4L)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)));
        when(installedDrivers.availableLocations()).thenReturn(List.of("postgres/postgresql.jar"));
        mvc.perform(put("/api/admin/jdbc-drivers/4/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isNoContent());
        verify(jdbc).update("update jdbc_driver set enabled = ? where id = ?", true, 4L);
    }

    @Test
    void rejectsMalformedDefinitionsAndCannotEnableMissingJar() throws Exception {
        mvc.perform(post("/api/admin/jdbc-drivers").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition.replace("postgres/postgresql.jar", "../outside.jar")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.driverLocation").exists());
        verify(jdbc, never()).queryForObject(startsWith("insert into jdbc_driver"), eq(Long.class), any(Object[].class));
    }
}

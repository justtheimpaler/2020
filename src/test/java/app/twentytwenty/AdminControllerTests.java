package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.Types;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

@WebMvcTest({AdminController.class, AuthController.class})
@Import(SecurityConfiguration.class)
class AdminControllerTests {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;

    private static final String DEFINITION = """
            {"databaseId":2,"title":"VIP clients","description":"Filter clients","sql":"select id from clients where vip = :vip",
             "scheduled":false,"previewLimit":100,
             "parameters":[{"name":"vip","label":"VIP only","type":"BOOLEAN","required":true}]}
            """;

    @BeforeEach
    void administratorExists() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), anyLong())).thenReturn(true);
        when(jdbc.queryForObject(startsWith("select exists(select 1 from access a join \"query\" current_query"),
                eq(Boolean.class), anyLong(), anyLong())).thenReturn(false);
        when(jdbc.queryForList(contains("for update of q, d"), eq(Boolean.class), anyLong())).thenReturn(List.of(true));
        when(jdbc.queryForList(contains("select c.id from color c"), eq(Long.class), anyLong())).thenReturn(List.of(1L));
    }

    @Test
    void ordinaryAndAnonymousUsersCannotAccessAnyAdminEndpoint() throws Exception {
        mvc.perform(get("/api/admin/catalog")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/catalog").with(user("alice"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/roles/31/queries").with(user("alice"))).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/roles/31/queries/204").with(user("alice")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/roles/31/queries/204").with(user("alice")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/queries").with(user("alice")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/queries/204").with(user("alice"))).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/queries/204").with(user("alice")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/queries/204/enabled").with(user("alice")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());
        verifyNoInteractions(jdbc);
    }

    @Test
    void everyAdminWriteRequiresCsrf() throws Exception {
        mvc.perform(put("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/queries/204/enabled").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());
        verifyNoInteractions(jdbc);
    }

    @Test
    void identityIncludesTheAuthenticatedAdministratorFlag() throws Exception {
        mvc.perform(get("/api/auth/me").with(user("root").roles("USER", "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.admin").value(true));
        mvc.perform(get("/api/auth/me").with(user("alice")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.admin").value(false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void loadsAdministratorRolesFromActiveGrantRecords() throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getString("username")).thenReturn("root");
        when(rs.getString("password_hash")).thenReturn("stored-password-hash");
        when(rs.getBoolean("enabled")).thenReturn(true);
        when(rs.getBoolean("is_admin")).thenReturn(true, false);
        when(jdbc.query(anyString(), any(RowMapper.class), eq("root"))).thenAnswer(invocation -> {
            RowMapper<UserDetails> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        });
        var users = new SecurityConfiguration().users(jdbc);
        assertTrue(users.loadUserByUsername("root").getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN")));
        assertFalse(users.loadUserByUsername("root").getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN")));
    }

    @Test
    void revokedAdministratorsCannotUseExistingSessions() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(false);
        mvc.perform(get("/api/admin/catalog").with(user("root").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
        verify(jdbc, never()).update(anyString(), anyLong(), anyLong());
    }

    @Test
    void administratorsCanReadAndChangeNamedRoleAccess() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(31L))).thenAnswer(invocation -> List.of(roleRow(invocation.getArgument(1), true)));
        when(jdbc.query(contains("from access a join profile added"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> List.of(accessRow(invocation.getArgument(1), 204L, "alice", "2026-12-01 10:00:00")));
        when(jdbc.update(contains("insert into access(role_id"), eq("root"), eq(31L), eq(204L))).thenReturn(1);
        mvc.perform(get("/api/admin/roles/31/queries").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].queryId").value(204))
                .andExpect(jsonPath("$[0].addedBy").value("alice"));
        for (int i = 0; i < 2; i++) {
            mvc.perform(put("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN")).with(csrf()))
                    .andExpect(status().isNoContent());
            mvc.perform(delete("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN")).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        verify(jdbc, times(2)).update(contains("insert into access(role_id, team_id, role_type, query_id, added_by, added_at, removed_by, removed_at)"),
                eq("root"), eq(31L), eq(204L));
        verify(jdbc, times(2)).update(contains("update access set removed_by"), eq("root"), eq(31L), eq(204L));
    }

    @Test
    void exposesAllRoleQueryAccessHistoryWithActorUsernames() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(31L))).thenAnswer(invocation -> List.of(roleRow(invocation.getArgument(1), true)));
        when(jdbc.query(contains("from access a join profile added"), any(RowMapper.class), eq(31L), eq(204L)))
                .thenAnswer(invocation -> List.of(accessHistoryRow(invocation.getArgument(1))));
        mvc.perform(get("/api/admin/roles/31/queries/204/history").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(9))
                .andExpect(jsonPath("$[0].queryId").value(204))
                .andExpect(jsonPath("$[0].addedBy").value("alice"))
                .andExpect(jsonPath("$[0].removedBy").value("root"));
    }

    @Test
    void rejectsAccessWhenNamedRoleDoesNotBelongToQueryTeam() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(31L))).thenAnswer(invocation -> List.of(roleRow(invocation.getArgument(1), true)));
        when(jdbc.queryForObject(contains("select exists(select 1 from access a where a.role_id"),
                eq(Boolean.class), eq(31L), eq(204L))).thenReturn(false);
        mvc.perform(put("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN")).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("The role must belong to the query's team"));
        verify(jdbc).update(contains("insert into access(role_id, team_id, role_type, query_id, added_by, added_at, removed_by, removed_at)"),
                eq("root"), eq(31L), eq(204L));
    }

    @Test
    void missingRolesAndQueriesReturnNotFound() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(31L))).thenReturn(List.of());
        mvc.perform(get("/api/admin/roles/31/queries").with(user("root").roles("ADMIN"))).andExpect(status().isNotFound());
        when(jdbc.query(anyString(), any(RowMapper.class), eq(31L))).thenAnswer(invocation -> List.of(roleRow(invocation.getArgument(1), true)));
        when(jdbc.queryForObject(contains("\"query\" where id"), eq(Boolean.class), eq(204L))).thenReturn(false);
        when(jdbc.queryForList(contains("for update of q, d"), eq(Boolean.class), eq(204L))).thenReturn(List.of());
        mvc.perform(delete("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN")).with(csrf()))
                .andExpect(status().isNotFound());
        verify(jdbc, never()).update(anyString(), anyLong(), anyLong());
    }

    @Test
    void createsAQueryAndItsBooleanParameterWithoutExecutingSqlOrGrantingAccess() throws Exception {
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(301));
        verify(jdbc).update(startsWith("insert into parameter"), eq(301L), eq(1), eq("vip"), eq("VIP only"),
                eq("BOOLEAN"), eq(true), isNull(), isNull(), isNull(), isNull(), isNull());
        verify(jdbc, never()).update(startsWith("insert into access"), anyLong(), anyLong());
    }

    @Test
    void createsAQueryAndGrantsItToEverySelectedQueryUserRole() throws Exception {
        String definition = DEFINITION.replace("\"scheduled\":false", "\"scheduled\":false,\"roleIds\":[31,32]");
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);
        when(jdbc.query(contains("r.id in ("), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> List.of(
                queryRoleRow(invocation.getArgument(1), 31L, true), queryRoleRow(invocation.getArgument(1), 32L, true)));
        when(jdbc.update(contains("insert into access(role_id"), any(Object[].class))).thenReturn(1);

        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(301));

        verify(jdbc, times(2)).update(contains("insert into access(role_id, team_id, role_type, query_id"), any(Object[].class));
    }

    @Test
    void choiceParametersRequireAValidCommaSeparatedOptionList() throws Exception {
        var invalidDefinitions = List.of(
                DEFINITION.replace("BOOLEAN", "STRING_SELECT_ONE_RADIO"),
                DEFINITION.replace("BOOLEAN", "STRING_SELECT_ONE_DROPDOWN")
                        .replace("\"required\":true}", "\"required\":true,\"optionValues\":\"Open,,Closed\"}"),
                DEFINITION.replace("BOOLEAN", "NUMERIC_SELECT_ONE_RADIO")
                        .replace("\"required\":true}", "\"required\":true,\"optionValues\":\"1,one\"}"),
                DEFINITION.replace("BOOLEAN", "NUMERIC_SELECT_ONE_DROPDOWN")
                        .replace("\"required\":true}", "\"required\":true,\"optionValues\":\"1,1.0\"}"),
                DEFINITION.replace("BOOLEAN", "NUMERIC_SELECT_MANY")
                        .replace("\"required\":true}", "\"required\":true,\"optionValues\":\"1,one\"}"),
                DEFINITION.replace("\"required\":true}", "\"required\":true,\"optionValues\":\"Open,Closed\"}"));
        for (String definition : invalidDefinitions) {
            mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors['parameters[0].optionValues']").exists());
        }
        verify(jdbc, never()).queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {
            "DATE", "DATE_RANGE", "DATETIME", "DATE_TIME_RANGE", "TIME", "WEEKDAY", "MONTH",
            "STRING_SELECT_ONE_RADIO", "NUMERIC_SELECT_ONE_RADIO",
            "STRING_SELECT_ONE_DROPDOWN", "NUMERIC_SELECT_ONE_DROPDOWN",
            "STRING_SELECT_MANY", "NUMERIC_SELECT_MANY"})
    void patternlessTypesIgnoreAndDoNotPersistCustomPatterns(ParameterType type) throws Exception {
        String sql = type.range() ? "select :vip_from, :vip_to" : "select :vip";
        String definition = DEFINITION.replace("select id from clients where vip = :vip", sql)
                .replace("BOOLEAN", type.name())
                .replace("\"required\":true}", "\"required\":true,\"pattern\":\"[\"}");
        String choices = type.selectChoice() ? (type.numericSelectChoice() ? "1,2.5,10" : "Open,Closed,Pending") : null;
        if (choices != null) definition = definition.replace("\"type\":\"" + type.name() + "\"",
                "\"type\":\"" + type.name() + "\",\"optionValues\":\"" + choices + "\"");
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);

        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());

        verify(jdbc).update(startsWith("insert into parameter"), eq(301L), eq(1), eq("vip"), eq("VIP only"),
                eq(type.databaseValue()), eq(true), isNull(), isNull(), isNull(), isNull(), eq(choices));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {
            "STRING_SELECT_ONE_RADIO", "NUMERIC_SELECT_ONE_RADIO",
            "STRING_SELECT_ONE_DROPDOWN", "NUMERIC_SELECT_ONE_DROPDOWN",
            "STRING_SELECT_MANY", "NUMERIC_SELECT_MANY"})
    void choiceTypesDoNotPersistMaximumLength(ParameterType type) throws Exception {
        String choices = type.numericSelectChoice() ? "1,2.5,10" : "Open,Closed,Pending";
        String definition = DEFINITION.replace("BOOLEAN", type.name())
                .replace("\"required\":true}", "\"required\":true,\"maxLength\":1,\"optionValues\":\"" + choices + "\"}");
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);

        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());

        verify(jdbc).update(startsWith("insert into parameter"), eq(301L), eq(1), eq("vip"), eq("VIP only"),
                eq(type.name()), eq(true), isNull(), isNull(), isNull(), isNull(), eq(choices));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {"DATE_RANGE", "DATE_TIME_RANGE", "YEAR", "YEAR_MONTH",
            "YEAR_RANGE", "YEAR_MONTH_RANGE", "SET_OF_WEEKDAYS", "WEEKDAY", "MONTH", "TIME", "TIME_RANGE",
            "STRING_SELECT_ONE_RADIO", "NUMERIC_SELECT_ONE_RADIO",
            "STRING_SELECT_ONE_DROPDOWN", "NUMERIC_SELECT_ONE_DROPDOWN",
            "STRING_SELECT_MANY", "NUMERIC_SELECT_MANY"})
    void createsAndUpdatesEveryNewParameterType(ParameterType type) throws Exception {
        String sql = switch (type) {
            case YEAR_MONTH -> "select :vip_year, :vip_month";
            case YEAR_MONTH_RANGE -> "select :vip_from_year, :vip_from_month, :vip_to_year, :vip_to_month";
            default -> type.range() ? "select :vip_from, :vip_to" : "select :vip";
        };
        String definition = DEFINITION.replace("select id from clients where vip = :vip", sql)
                .replace("BOOLEAN", type.name());
        if (type == ParameterType.YEAR || type == ParameterType.YEAR_MONTH) {
            definition = definition.replace("\"required\":true}",
                    "\"required\":true,\"pattern\":\"^never-matches$\",\"maxLength\":1}");
        }
        String choices = type.selectChoice() ? (type.numericSelectChoice() ? "1,2.5,10" : "Open,Closed,Pending") : null;
        if (choices != null) definition = definition.replace("\"type\":\"" + type.name() + "\"",
                "\"type\":\"" + type.name() + "\",\"optionValues\":\"" + choices + "\"");
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());
        mvc.perform(put("/api/admin/queries/301").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        if (type == ParameterType.YEAR) {
            verify(jdbc, times(2)).update(startsWith("insert into parameter"), eq(301L), eq(1), eq("vip"), eq("VIP only"),
                    eq(type.databaseValue()), eq(true), isNull(), isNull(), eq(DEFAULT_YEAR_MINIMUM), eq(DEFAULT_YEAR_MAXIMUM), eq(choices));
        } else {
            verify(jdbc, times(2)).update(startsWith("insert into parameter"), eq(301L), eq(1), eq("vip"), eq("VIP only"),
                    eq(type.databaseValue()), eq(true), isNull(), isNull(), isNull(), isNull(), eq(choices));
        }
    }

    @Test
    void acceptsCustomYearBoundsAndRejectsInvalidYearLimits() throws Exception {
        String custom = DEFINITION.replace("BOOLEAN", "YEAR")
                .replace("\"required\":true}", "\"required\":true,\"minimum\":2000,\"maximum\":2030}");
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);

        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(custom)).andExpect(status().isCreated());
        verify(jdbc).update(startsWith("insert into parameter"), eq(301L), eq(1), eq("vip"), eq("VIP only"),
                eq("YEAR"), eq(true), isNull(), isNull(), eq(java.math.BigDecimal.valueOf(2000)),
                eq(java.math.BigDecimal.valueOf(2030)), isNull());

        for (String invalid : List.of(
                DEFINITION.replace("BOOLEAN", "YEAR").replace("\"required\":true}", "\"required\":true,\"minimum\":0}"),
                DEFINITION.replace("BOOLEAN", "YEAR").replace("\"required\":true}", "\"required\":true,\"maximum\":10000}"),
                DEFINITION.replace("BOOLEAN", "YEAR").replace("\"required\":true}", "\"required\":true,\"minimum\":2100,\"maximum\":2000}"),
                DEFINITION.replace("BOOLEAN", "YEAR").replace("\"required\":true}", "\"required\":true,\"minimum\":1900.5}"))) {
            mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalid)).andExpect(status().isBadRequest());
        }
        verify(jdbc, times(1)).queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class));
    }

    @Test
    void rejectsMissingRangeEndpointsAndCollidingSqlBindingNames() throws Exception {
        String missingEndpoint = DEFINITION.replace("BOOLEAN", "DATE_RANGE")
                .replace("select id from clients where vip = :vip", "select :vip_from");
        String collision = DEFINITION.replace("BOOLEAN", "DATE_RANGE")
                .replace("select id from clients where vip = :vip", "select :vip_from, :vip_to")
                .replace("\"required\":true}]", "\"required\":true},{\"name\":\"vip_from\",\"label\":\"Collision\",\"type\":\"DATE\",\"required\":true}]");
        for (String definition : List.of(missingEndpoint, collision)) {
            mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isBadRequest());
        }
        verify(jdbc, never()).queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class));
    }

    @Test
    void legacyActionFlagsAreIgnoredAndNeverPersisted() throws Exception {
        String definition = DEFINITION.replace("\"scheduled\":false",
                "\"actions\":{\"preview\":false,\"csv\":false,\"xlsx\":false,\"email\":true},\"scheduled\":false");
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());
        mvc.perform(put("/api/admin/queries/301").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        var insertedSql = org.mockito.ArgumentCaptor.forClass(String.class);
        var insertedArgs = org.mockito.ArgumentCaptor.forClass(Object[].class);
        var updatedArgs = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(insertedSql.capture(), eq(Long.class), insertedArgs.capture());
        verify(jdbc).update(argThat(sql -> sql.startsWith("update \"query\"") && !sql.contains("allow_")), updatedArgs.capture());
        assertFalse(insertedSql.getValue().contains("allow_"));
        assertEquals(16, insertedArgs.getValue().length);
        assertEquals(17, updatedArgs.getValue().length);
        assertEquals(false, insertedArgs.getValue()[5]);
        assertEquals(false, updatedArgs.getValue()[5]);
    }

    @Test
    void persistsChosenColorIdsRatherThanHexadecimalValues() throws Exception {
        String definition = DEFINITION.replace("\"scheduled\":false", "\"colorId\":77,\"scheduled\":false");
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());
        mvc.perform(put("/api/admin/queries/301").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        var inserted = org.mockito.ArgumentCaptor.forClass(Object[].class);
        var updated = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(startsWith("insert into \"query\""), eq(Long.class), inserted.capture());
        verify(jdbc).update(startsWith("update \"query\" set team_id"), updated.capture());
        assertEquals(77L, inserted.getValue()[14]);
        assertEquals(77L, updated.getValue()[14]);
        verify(jdbc, times(2)).queryForObject("select exists(select 1 from color where id = ?)", Boolean.class, 77L);
    }

    @Test
    void suggestsUnusedOrLeastUsedDatabaseColorWhenOmitted() throws Exception {
        when(jdbc.queryForList(contains("select c.id from color c"), eq(Long.class), eq(2L)))
                .thenReturn(List.of(82L));
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isCreated());
        var inserted = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(startsWith("insert into \"query\""), eq(Long.class), inserted.capture());
        assertEquals(82L, inserted.getValue()[14]);
        verify(jdbc).queryForList(argThat(sql -> sql.contains("q.color_id = c.id and q.database_id = ?")
                && sql.contains("order by count(q.id), c.id")), eq(Long.class), eq(2L));
    }

    @Test
    void rejectsInvalidOrUnknownColorIdsBeforeWriting() throws Exception {
        when(jdbc.queryForObject(contains("from color where id"), eq(Boolean.class), eq(999L))).thenReturn(false);
        for (long color : List.of(0L, -1L, 999L)) {
            String definition = DEFINITION.replace("\"scheduled\":false", "\"colorId\":" + color + ",\"scheduled\":false");
            mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.colorId").exists());
            mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isBadRequest());
        }
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(jdbc, never()).queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void exposesPaletteIdsAndHexValuesLoadedFromTheColorTable() throws Exception {
        var row = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(77L);
        when(row.getLong("color_id")).thenReturn(82L);
        when(row.getString("rbg")).thenReturn("#AaBB00");
        when(row.getBoolean("vivid_color")).thenReturn(true);
        when(jdbc.query(eq("select id, rbg, vivid_color from color order by id"), any(RowMapper.class)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)));
        when(jdbc.query(contains("q.color_id"), any(RowMapper.class), eq(true), eq("root"), isNull()))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)));
        mvc.perform(get("/api/admin/catalog").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.queryColors.length()").value(1))
                .andExpect(jsonPath("$.queryColors[0].id").value(77))
                .andExpect(jsonPath("$.queryColors[0].rbg").value("#AaBB00"))
                .andExpect(jsonPath("$.queryColors[0].vividColor").value(true))
                .andExpect(jsonPath("$.queries[0].colorId").value(82));
    }

    @Test
    @SuppressWarnings("unchecked")
    void exposesParameterTypeCaptionsInDatabaseOrdering() throws Exception {
        var weekday = mock(ResultSet.class);
        when(weekday.getString("type")).thenReturn("WEEKDAY");
        when(weekday.getString("caption")).thenReturn("Weekday caption");
        var month = mock(ResultSet.class);
        when(month.getString("type")).thenReturn("MONTH");
        when(month.getString("caption")).thenReturn("Month caption");
        when(jdbc.query(eq("select type, caption from parameter_type order by ordering"), any(RowMapper.class)))
                .thenAnswer(invocation -> {
                    RowMapper<AdminController.ParameterTypeOption> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(weekday, 0), mapper.mapRow(month, 1));
                });

        mvc.perform(get("/api/admin/catalog").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parameterTypes[0].type").value("WEEKDAY"))
                .andExpect(jsonPath("$.parameterTypes[0].caption").value("Weekday caption"))
                .andExpect(jsonPath("$.parameterTypes[1].type").value("MONTH"))
                .andExpect(jsonPath("$.parameterTypes[1].caption").value("Month caption"));
    }

    @Test
    void omittedColorPreservesTheExistingReferenceWhenEditing() throws Exception {
        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isNoContent());
        var updated = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(contains("color_id = coalesce(?, color_id)"), updated.capture());
        assertNull(updated.getValue()[14]);
        verify(jdbc, never()).queryForList(contains("select c.id from color c"), eq(Long.class), anyLong());
    }

    @Test
    void creationWithoutAConfiguredPaletteReturnsAFieldError() throws Exception {
        when(jdbc.queryForList(contains("select c.id from color c"), eq(Long.class), anyLong())).thenReturn(List.of());
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.colorId").value("No query colors are configured"));
        verify(jdbc, never()).queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class));
    }

    @Test
    void parameterInsertFailureRollsBackTheQueryTransaction() throws Exception {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(301L);
        when(jdbc.update(startsWith("insert into parameter"), any(Object[].class)))
                .thenThrow(new DataIntegrityViolationException("Parameter insert failed"));
        var proxy = new ProxyFactory(new AdminController(jdbc));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(source), new AnnotationTransactionAttributeSource()));
        var controller = (AdminController) proxy.getProxy();
        var definition = new AdminController.NewQuery(2, "VIP clients", "", "select :vip",
                new Actions(true, false, false, false), false, null, 100, null, null,
                List.of(new AdminController.NewParameter("vip", "VIP", ParameterType.BOOLEAN, true, null, null, null, null)));
        assertThrows(DataIntegrityViolationException.class, () -> controller.create(() -> "root", definition));
        verify(connection).rollback();
        assertThrows(DataIntegrityViolationException.class, () -> controller.update(() -> "root", 204L, definition));
        verify(connection, times(2)).rollback();
        verify(connection, never()).commit();
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void administratorsCanLoadSqlAndParametersForEditingWithoutExposingConnectionDetails() throws Exception {
        var definition = new AdminController.NewQuery(2, "VIP clients", "Filter clients", "select :vip",
                new Actions(true, false, false, false), false, null, 100, null, null, List.of(), null, AttachmentType.CSV);
        var parameterRow = mock(ResultSet.class);
        when(parameterRow.getString("name")).thenReturn("vip");
        when(parameterRow.getString("label")).thenReturn("VIP");
        when(parameterRow.getString("type")).thenReturn("STRING_SELECT_ONE_DROPDOWN");
        when(parameterRow.getBoolean("required")).thenReturn(true);
        when(parameterRow.getString("option_values")).thenReturn("Open,Closed");
        when(jdbc.query(contains("as assigned_roles"), any(RowMapper.class), eq(204L)))
                .thenReturn(List.of(new AdminController.QueryDetails(204L, true, 2, definition)));
        when(jdbc.query(startsWith("select * from parameter"), any(RowMapper.class), eq(204L)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(parameterRow, 0)));
        mvc.perform(get("/api/admin/queries/204").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.assignedRoles").value(2)).andExpect(jsonPath("$.definition.sql").value("select :vip"))
                .andExpect(jsonPath("$.definition.parameters[0].type").value("STRING_SELECT_ONE_DROPDOWN"))
                .andExpect(jsonPath("$.definition.parameters[0].optionValues").value("Open,Closed"))
                .andExpect(jsonPath("$.definition.attachmentType").value("CSV"))
                .andExpect(jsonPath("$.definition.actions.preview").value(true))
                .andExpect(jsonPath("$.definition.actions.csv").value(true))
                .andExpect(jsonPath("$.definition.actions.xlsx").value(true))
                .andExpect(jsonPath("$.definition.actions.email").value(false))
                .andExpect(jsonPath("$.definition.configCode").doesNotExist());
    }

    @Test
    void queryDetailsIncludeRoleIdsForEditorPreselection() throws Exception {
        var definition = new AdminController.NewQuery(2, "VIP clients", "", "select 1",
                new Actions(true, false, false, false), false, null, 100, null, null, List.of());
        when(jdbc.query(contains("as assigned_roles"), any(RowMapper.class), eq(204L)))
                .thenReturn(List.of(new AdminController.QueryDetails(204L, true, 2, definition)));
        when(jdbc.queryForList(contains("select role_id from access"), eq(Long.class), eq(204L)))
                .thenReturn(List.of(31L, 32L));
        mvc.perform(get("/api/admin/queries/204").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.definition.roleIds[0]").value(31))
                .andExpect(jsonPath("$.definition.roleIds[1]").value(32));
    }

    @Test
    @SuppressWarnings("unchecked")
    void detailsDeriveActionsWithoutReadingRemovedColumns() throws Exception {
        var row = mock(ResultSet.class);
        when(row.getBoolean(startsWith("allow_"))).thenThrow(new java.sql.SQLException("Removed column"));
        when(row.getString("attachment_type")).thenReturn("XLSX");
        when(row.getString("email_cc")).thenReturn("audit@example.com");
        when(row.getString("email_body")).thenReturn("Please review.\nThank you.");
        when(row.getLong("color_id")).thenReturn(77L);
        when(jdbc.query(contains("as assigned_roles"), any(RowMapper.class), eq(204L)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(row, 0)));
        for (boolean scheduled : List.of(false, true)) {
            when(row.getBoolean("scheduled")).thenReturn(scheduled);
            mvc.perform(get("/api/admin/queries/204").with(user("root").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.definition.actions.preview").value(true))
                    .andExpect(jsonPath("$.definition.actions.csv").value(true))
                    .andExpect(jsonPath("$.definition.actions.xlsx").value(true))
                    .andExpect(jsonPath("$.definition.actions.email").value(scheduled))
                    .andExpect(jsonPath("$.definition.emailCc").value("audit@example.com"))
                    .andExpect(jsonPath("$.definition.colorId").value(77))
                    .andExpect(jsonPath("$.definition.queryColor").doesNotExist())
                    .andExpect(jsonPath("$.definition.emailBody").value("Please review.\nThank you."));
        }
    }

    @Test
    void editingReplacesParametersInOrderWithoutChangingGrantsOrEnabledState() throws Exception {
        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION)).andExpect(status().isNoContent());
        var ordered = inOrder(jdbc);
        ordered.verify(jdbc).queryForList(contains("for update of q, d"), eq(Boolean.class), eq(204L));
        ordered.verify(jdbc).update("delete from parameter where query_id = ?", 204L);
        ordered.verify(jdbc).update(startsWith("update \"query\" set team_id"), any(Object[].class));
        ordered.verify(jdbc).update(startsWith("insert into parameter"), eq(204L), eq(1), eq("vip"), eq("VIP only"),
                eq("BOOLEAN"), eq(true), isNull(), isNull(), isNull(), isNull(), isNull());
        verify(jdbc, never()).update(startsWith("delete from access"), any(Object[].class));
        verify(jdbc, never()).update(startsWith("update \"query\" set enabled"), any(Object[].class));
        verify(jdbc, never()).update(startsWith("insert into access"), any(Object[].class));
    }

    @Test
    void savingRoleSelectionRemovesUncheckedGrantsAndPreservesSelectedGrants() throws Exception {
        String definition = DEFINITION.replace("\"scheduled\":false", "\"scheduled\":false,\"roleIds\":[31]");
        when(jdbc.query(contains("r.id in ("), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> List.of(queryRoleRow(invocation.getArgument(1), 31L, true)));
        when(jdbc.queryForList(contains("select role_id from access where query_id"), eq(Long.class), eq(204L)))
                .thenReturn(List.of(31L, 32L));

        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());

        verify(jdbc).update(contains("update access set removed_by"), eq("root"), eq(32L), eq(204L));
        verify(jdbc, never()).update(contains("insert into access(role_id"), any(Object[].class));
    }

    @Test
    void scheduledConversionDeletesOldParametersBeforeUpdatingTheCompositeForeignKey() throws Exception {
        String definition = """
                {"databaseId":2,"title":"All clients","sql":"select id from clients",
                 "actions":{"preview":true,"csv":false,"xlsx":false,"email":false},"scheduled":true,
                 "cronSchedule":"0 0 8 * * ?","emailTo":"reports@example.com","parameters":[]}
                """;
        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        var ordered = inOrder(jdbc);
        ordered.verify(jdbc).update("delete from parameter where query_id = ?", 204L);
        ordered.verify(jdbc).update(startsWith("update \"query\" set team_id"), any(Object[].class));
        verify(jdbc, never()).update(startsWith("insert into parameter"), any(Object[].class));
    }

    @Test
    void invalidEditsDoNotDeleteExistingParameters() throws Exception {
        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION.replace(":vip", ":missing")))
                .andExpect(status().isBadRequest());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void disabledQueriesCannotBeAssignedButExistingGrantsCanBeRemoved() throws Exception {
        when(jdbc.queryForList(contains("for update of q, d"), eq(Boolean.class), eq(204L))).thenReturn(List.of(false));
        when(jdbc.query(anyString(), any(RowMapper.class), eq(31L))).thenAnswer(invocation -> List.of(roleRow(invocation.getArgument(1), true)));
        mvc.perform(put("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN")).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message")
                        .value("Disabled queries or databases cannot be assigned to users"));
        when(jdbc.queryForObject(contains("\"query\" where id"), eq(Boolean.class), eq(204L))).thenReturn(true);
        mvc.perform(delete("/api/admin/roles/31/queries/204").with(user("root").roles("ADMIN")).with(csrf()))
                .andExpect(status().isNoContent());
        verify(jdbc, never()).update(startsWith("insert into access"), any(Object[].class));
        verify(jdbc).update(contains("update access set removed_by"), eq("root"), eq(31L), eq(204L));
    }

    @Test
    void assignedQueriesCannotBeDisabled() throws Exception {
        when(jdbc.queryForObject(contains("access where query_id"), eq(Boolean.class), eq(204L))).thenReturn(true);
        mvc.perform(put("/api/admin/queries/204/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message")
                        .value("Query is in use. Remove all role access before disabling it"));
        verify(jdbc, never()).update(startsWith("update \"query\" set enabled"), any(Object[].class));
    }

    @Test
    void unassignedQueriesCanBeDisabledAndReenabledUnderTheSameLockUsedByAssignments() throws Exception {
        when(jdbc.queryForObject(contains("access where query_id"), eq(Boolean.class), eq(204L))).thenReturn(false);
        mvc.perform(put("/api/admin/queries/204/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isNoContent());
        var ordered = inOrder(jdbc);
        ordered.verify(jdbc).queryForList(contains("for update of q, d"), eq(Boolean.class), eq(204L));
        ordered.verify(jdbc).queryForObject(contains("access where query_id"), eq(Boolean.class), eq(204L));
        ordered.verify(jdbc).update(contains("update \"query\" set enabled = ?"), eq(false), eq("root"), eq(204L));
        mvc.perform(put("/api/admin/queries/204/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isNoContent());
        verify(jdbc).update(contains("update \"query\" set enabled = ?"), eq(true), eq("root"), eq(204L));
    }

    @Test
    void invalidDefinitionsAreRejectedBeforeAnyInserts() throws Exception {
        for (String invalid : List.of(
                """
                {"databaseId":2,"title":"Test","sql":"select ? as value",
                 "actions":{"preview":true,"csv":false,"xlsx":false,"email":false},"scheduled":false,"parameters":[]}
                """,
                DEFINITION.replace("select id from clients where vip = :vip", "delete from clients"),
                DEFINITION.replace(":vip", ":missing"),
                DEFINITION.replace("\"scheduled\":false", "\"scheduled\":true"),
                DEFINITION.replace("\"previewLimit\":100", "\"previewLimit\":0"),
                DEFINITION.replace("\"name\":\"vip\"", "\"name\":\"bad-name\""),
                DEFINITION.replace("\"required\":true", "\"required\":true,\"maxLength\":3"))) {
            mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isNotEmpty());
        }
        verify(jdbc, never()).queryForObject(startsWith("insert"), eq(Long.class), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void scheduledQueriesRequireValidCronBeforeCreatingOrUpdating() throws Exception {
        for (String cronProperty : List.of("", ",\"cronSchedule\":null", ",\"cronSchedule\":\"\"",
                ",\"cronSchedule\":\"   \"", ",\"cronSchedule\":\"not a cron\"",
                ",\"cronSchedule\":\"0 8 * * *\"", ",\"cronSchedule\":\"0 60 8 * * ?\"",
                ",\"cronSchedule\":\"0 0 24 * * ?\"", ",\"cronSchedule\":\"0 0 8 * * *\"",
                ",\"cronSchedule\":\"0 0 8 * * ? invalid\"", ",\"cronSchedule\":\"0 0 8 * * ? 2030 extra\"",
                ",\"cronSchedule\":\"" + "x".repeat(1001) + "\"")) {
            String definition = """
                    {"databaseId":2,"title":"Daily clients","sql":"select 1","scheduled":true,
                     "emailTo":"reports@example.com","parameters":[]%s}
                    """.formatted(cronProperty);
            mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.cronSchedule")
                            .value("Scheduled queries require a valid Quartz cron expression"));
            mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.cronSchedule")
                            .value("Scheduled queries require a valid Quartz cron expression"));
        }
        verify(jdbc, never()).queryForObject(startsWith("insert"), eq(Long.class), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(jdbc, never()).queryForList(contains("for update"), eq(Boolean.class), anyLong());
    }

    @Test
    void validRawCronCannotBypassInvalidStructuredOptionsOnCreateOrUpdate() throws Exception {
        String definition = """
                {"databaseId":2,"title":"Daily clients","sql":"select 1","scheduled":true,
                 "cronSchedule":"0 0 8 * * ?","emailTo":"reports@example.com","parameters":[],"schedule":{
                   "dayOfMonth":{"mode":"ALL"},"hour":{"mode":"VALUES","values":[8]},
                   "minute":{"mode":"VALUES","values":[0]},"weekday":{"mode":"ALL"},"month":{"mode":"ALL"}}}
                """;
        for (String invalid : List.of(
                definition.replace("\"values\":[8]", "\"values\":[24]"),
                definition.replace("\"values\":[0]", "\"values\":[60]"),
                definition.replace("\"dayOfMonth\":{\"mode\":\"ALL\"}", "\"dayOfMonth\":{\"mode\":\"VALUES\",\"values\":[0]}"),
                definition.replace("\"weekday\":{\"mode\":\"ALL\"}", "\"weekday\":{\"mode\":\"LAST_DAY\"}"),
                definition.replace("\"month\":{\"mode\":\"ALL\"}", "\"month\":{\"mode\":\"VALUES\",\"values\":[13]}"))) {
            mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.cronSchedule").exists());
            mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.cronSchedule").exists());
        }
        verify(jdbc, never()).queryForObject(startsWith("insert"), eq(Long.class), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(jdbc, never()).queryForList(contains("for update"), eq(Boolean.class), anyLong());
    }

    @Test
    void scheduledQueriesCanBeCreatedAndUpdatedWithValidLegacyCron() throws Exception {
        String definition = """
                {"databaseId":2,"title":"Daily clients","sql":"select 1","scheduled":true,
                 "cronSchedule":" 0 0 8 * * ? ","emailTo":"reports@example.com","parameters":[]}
                """;
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(302L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());
        mvc.perform(put("/api/admin/queries/302").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        var inserted = org.mockito.ArgumentCaptor.forClass(Object[].class);
        var updated = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(startsWith("insert into \"query\""), eq(Long.class), inserted.capture());
        verify(jdbc).update(startsWith("update \"query\" set team_id"), updated.capture());
        assertEquals("0 0 8 * * ?", inserted.getValue()[6]);
        assertEquals("0 0 8 * * ?", updated.getValue()[6]);
    }

    @Test
    void createsStructuredSchedulesAndRejectsInvalidOrIneligibleOptions() throws Exception {
        String definition = """
                {"databaseId":2,"title":"Daily clients","sql":"select id from clients",
                 "actions":{"preview":true,"csv":false,"xlsx":false,"email":false},"scheduled":true,"attachmentType":"CSV",
                 "emailTo":"reports@example.com","parameters":[],"schedule":{
                   "dayOfMonth":{"mode":"ALL"},"hour":{"mode":"EVERY","every":3},
                   "minute":{"mode":"VALUES","values":[0,30]},"weekday":{"mode":"RANGE","from":1,"to":5},
                   "month":{"mode":"ALL"}}}
                """;
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(302L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(302));
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(contains("schedule_options"), eq(Long.class), args.capture());
        assertEquals("0 0,30 0/3 * * ?", args.getValue()[6]);
        assertEquals("CSV", args.getValue()[11]);
        var stored = QuerySchedule.fromJson((String) args.getValue()[10]);
        assertEquals(QuerySchedule.Mode.RANGE, stored.weekday().mode());
        assertEquals(1, stored.weekday().from());
        assertEquals(5, stored.weekday().to());
        for (String invalid : List.of(definition.replace("\"every\":3", "\"every\":0"),
                definition.replace("\"values\":[0,30]", "\"values\":[]"),
                definition.replace("\"from\":1,\"to\":5", "\"from\":5,\"to\":1"),
                definition.replace("\"scheduled\":true", "\"scheduled\":false"),
                definition.replace("\"emailTo\":\"reports@example.com\"", "\"emailTo\":\"\""))) {
            mvc.perform(put("/api/admin/queries/302").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isNotEmpty());
        }
        verify(jdbc, never()).update(startsWith("delete from parameter"), anyLong());
    }

    @Test
    void createsAndUpdatesLastDaySchedules() throws Exception {
        String definition = """
                {"databaseId":2,"title":"Month end","sql":"select 1","scheduled":true,
                 "emailTo":"reports@example.com","parameters":[],"schedule":{
                   "dayOfMonth":{"mode":"LAST_DAY"},"hour":{"mode":"VALUES","values":[8]},
                   "minute":{"mode":"VALUES","values":[0]},"weekday":{"mode":"ALL"},"month":{"mode":"ALL"}}}
                """;
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(302L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());
        mvc.perform(put("/api/admin/queries/302").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        var inserted = org.mockito.ArgumentCaptor.forClass(Object[].class);
        var updated = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(startsWith("insert into \"query\""), eq(Long.class), inserted.capture());
        verify(jdbc).update(startsWith("update \"query\" set team_id"), updated.capture());
        for (var args : List.of(inserted.getValue(), updated.getValue())) {
            assertEquals("0 0 8 L * ?", args[6]);
            assertEquals(QuerySchedule.Mode.LAST_DAY, QuerySchedule.fromJson((String) args[10]).dayOfMonth().mode());
        }
    }

    @Test
    void updatesAttachmentTypeAndRejectsUnsupportedFormats() throws Exception {
        String definition = """
                {"databaseId":2,"title":"Email only","sql":"select 1","scheduled":true,
                 "actions":{"preview":false,"csv":false,"xlsx":false},"attachmentType":"CSV",
                 "cronSchedule":"0 0 8 * * ?","emailTo":"reports@example.com","parameters":[]}
                """;
        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(startsWith("update \"query\" set team_id"), args.capture());
        assertEquals(true, args.getValue()[5]);
        assertEquals("CSV", args.getValue()[11]);
        mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition.replace("\"CSV\"", "\"PDF\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createsAndUpdatesNormalizedRecipientListsCcAndBody() throws Exception {
        String definition = """
                {"databaseId":2,"title":"Daily clients","sql":"select 1","scheduled":true,
                 "cronSchedule":"0 0 8 * * ?","emailTo":" one@example.com , two@example.com ",
                 "emailCc":" audit@example.com , owner@example.com ","emailBody":"Please review.","parameters":[]}
                """;
        when(jdbc.queryForObject(startsWith("insert into \"query\""), eq(Long.class), any(Object[].class))).thenReturn(302L);
        mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isCreated());
        mvc.perform(put("/api/admin/queries/302").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition)).andExpect(status().isNoContent());
        var inserted = org.mockito.ArgumentCaptor.forClass(Object[].class);
        var updated = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(startsWith("insert into \"query\""), eq(Long.class), inserted.capture());
        verify(jdbc).update(startsWith("update \"query\" set team_id"), updated.capture());
        for (var args : List.of(inserted.getValue(), updated.getValue())) {
            assertEquals("one@example.com,two@example.com", args[8]);
            assertEquals("audit@example.com,owner@example.com", args[12]);
            assertEquals("Please review.", args[13]);
        }
    }

    @Test
    void rejectsMalformedToCcAndOversizedBodyBeforeCreateOrUpdate() throws Exception {
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        for (String field : List.of("emailTo", "emailCc", "emailBody")) {
            for (String invalid : field.equals("emailBody") ? List.of("x".repeat(1001))
                    : List.of("not-an-email", "one@example.com,", "one@example.com;two@example.com",
                            "Name <one@example.com>", "\r\n", "x".repeat(201))) {
                var definition = new java.util.LinkedHashMap<String, Object>(Map.of("databaseId", 2,
                        "title", "Daily clients", "sql", "select 1", "scheduled", true,
                        "cronSchedule", "0 0 8 * * ?", "emailTo", "reports@example.com"));
                definition.put(field, invalid);
                String body = json.writeValueAsString(definition);
                mvc.perform(post("/api/admin/queries").with(user("root").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors." + field).exists());
                mvc.perform(put("/api/admin/queries/204").with(user("root").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors." + field).exists());
            }
        }
        verify(jdbc, never()).queryForObject(startsWith("insert"), eq(Long.class), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void booleanValuesAreStrictlyTypedAndFalseIsValidForRequiredParameters() {
        var validator = new ParameterValidator();
        var parameter = new Parameter(1, "vip", "VIP", ParameterType.BOOLEAN, true, null, null, null, null);
        for (String value : List.of("true", "false")) {
            var bindings = validator.validate(List.of(parameter), Map.of("vip", value));
            assertEquals(Boolean.valueOf(value), bindings.getValue("vip"));
            assertEquals(Types.BOOLEAN, bindings.getSqlType("vip"));
        }
        for (String value : List.of("yes", "1", "TRUE", ""))
            assertThrows(ParameterValidator.InvalidParameters.class, () -> validator.validate(List.of(parameter), Map.of("vip", value)));
        assertThrows(ParameterValidator.InvalidParameters.class, () -> validator.validate(List.of(parameter), Map.of()));
        var optional = new Parameter(2, "vip", "VIP", ParameterType.BOOLEAN, false, null, null, null, null);
        var bindings = validator.validate(List.of(optional), Map.of());
        assertNull(bindings.getValue("vip"));
        assertEquals(Types.BOOLEAN, bindings.getSqlType("vip"));
    }

    private Object roleRow(RowMapper mapper, boolean enabled) throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getString("role_type")).thenReturn("QUERY USER");
        when(rs.getObject("team_id", Long.class)).thenReturn(3L);
        when(rs.getBoolean("enabled")).thenReturn(enabled);
        return mapper.mapRow(rs, 0);
    }

    private Object accessRow(RowMapper mapper, long queryId, String addedBy, String addedAt) throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getLong("query_id")).thenReturn(queryId);
        when(rs.getString("added_by")).thenReturn(addedBy);
        when(rs.getObject("added_at", java.time.LocalDateTime.class)).thenReturn(java.time.LocalDateTime.parse(addedAt.replace(' ', 'T')));
        return mapper.mapRow(rs, 0);
    }

    private Object accessHistoryRow(RowMapper mapper) throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(9L);
        when(rs.getLong("query_id")).thenReturn(204L);
        when(rs.getString("added_by")).thenReturn("alice");
        when(rs.getObject("added_at", java.time.LocalDateTime.class)).thenReturn(java.time.LocalDateTime.parse("2026-12-01T10:00:00"));
        when(rs.getString("removed_by")).thenReturn("root");
        when(rs.getObject("removed_at", java.time.LocalDateTime.class)).thenReturn(java.time.LocalDateTime.parse("2026-12-02T10:00:00"));
        return mapper.mapRow(rs, 0);
    }

    private Object queryRoleRow(RowMapper mapper, long id, boolean enabled) throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(id);
        when(rs.getBoolean("enabled")).thenReturn(enabled);
        return mapper.mapRow(rs, 0);
    }
}
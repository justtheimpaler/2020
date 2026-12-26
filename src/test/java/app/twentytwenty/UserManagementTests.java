package app.twentytwenty;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({UserManagementController.class, AdminController.class, AuthController.class})
@Import(SecurityConfiguration.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class UserManagementTests {
    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder encoder;
    @MockitoBean JdbcTemplate jdbc;

    private static final String MAINTAINER = """
            {"username":"alice1","password":"a-long-new-password","role":"MAINTAINER","databaseIds":[2]}
            """;
    private static final String QUERY = """
            {"databaseId":2,"title":"Sales","sql":"select 1","scheduled":false,"parameters":[]}
            """;

    @BeforeEach
    void catalog() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), anyLong())).thenReturn(true);
        ssoProperty();
        when(jdbc.queryForList(contains("for update of q, d"), eq(Boolean.class), anyLong())).thenReturn(List.of(true));
        lockUser("alice", true);
        when(jdbc.queryForObject(startsWith("insert into app_user"), eq(Long.class), any(Object[].class))).thenReturn(7L);
        when(jdbc.queryForObject(startsWith("select id, username"), any(RowMapper.class), eq(7L)))
                .thenReturn(new UserManagementController.Account(7, "alice", true, UserManagementController.Role.MAINTAINER, List.of(2L)));
    }

    private void ssoProperty(String... values) {
        when(jdbc.queryForList("select value from property where name = ?", String.class, "SSO_ENABLED"))
                .thenReturn(List.of(values));
    }

    private void lockUser(String username, boolean enabled) throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getString("username")).thenReturn(username);
        when(rs.getBoolean("enabled")).thenReturn(enabled);
        when(jdbc.query(contains("where id = ? for update"), any(RowMapper.class), eq(7L)))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(rs, 0)));
    }

    private void maintainer(boolean inScope) {
        when(jdbc.queryForObject(contains("and enabled and admin"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("and enabled and maintainer"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), anyLong())).thenReturn(inScope);
    }

    @Test
    void userLifecycleEndpointsAreAdministratorOnlyAndRequireCsrf() throws Exception {
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users/settings")).andExpect(status().isUnauthorized());
        for (String name : List.of("ordinary", "boss")) {
            String role = name.equals("boss") ? "MAINTAINER" : "USER";
            mvc.perform(get("/api/admin/users").with(user(name).roles(role))).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/users/settings").with(user(name).roles(role))).andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/users").with(user(name).roles(role)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER)).andExpect(status().isForbidden());
            mvc.perform(put("/api/admin/users/7").with(user(name).roles(role)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER)).andExpect(status().isForbidden());
            mvc.perform(put("/api/admin/users/7/enabled").with(user(name).roles(role)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/users/7/history").with(user(name).roles(role))).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/users/7").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/users/7/enabled").with(user("root").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void settingsOnlyHidePasswordsForAnExplicitFalseProperty() throws Exception {
        for (String value : List.of("false", " FALSE ", "true", " TRUE ", "invalid")) {
            ssoProperty(value);
            mvc.perform(get("/api/admin/users/settings").with(user("root").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ssoEnabled").value(!value.trim().equalsIgnoreCase("false")))
                    .andExpect(jsonPath("$.automaticPassword").value(value.trim().equalsIgnoreCase("true")))
                    .andExpect(jsonPath("$.password").doesNotExist());
        }
        ssoProperty();
        mvc.perform(get("/api/admin/users/settings").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ssoEnabled").value(true))
                .andExpect(jsonPath("$.automaticPassword").value(false));
    }

    @Test
    void ssoCreationAssignsEncodedARegardlessOfClientPassword() throws Exception {
        ssoProperty(" TRUE ");
        var definitions = List.of(MAINTAINER.replace("a-long-new-password", ""),
                MAINTAINER.replace("\"a-long-new-password\"", "null"),
                MAINTAINER.replace("\"password\":\"a-long-new-password\",", ""),
                MAINTAINER, MAINTAINER.replace("a-long-new-password", "a"),
                MAINTAINER.replace("a-long-new-password", "é".repeat(40)));
        for (String definition : definitions) {
            mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.password").doesNotExist())
                    .andExpect(jsonPath("$.passwordHash").doesNotExist());
        }
        var args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, times(definitions.size())).queryForObject(startsWith("insert into app_user"), eq(Long.class), args.capture());
        for (Object[] values : args.getAllValues()) {
            String hash = (String) values[1];
            assertNotEquals("a", hash);
            assertTrue(encoder.matches("a", hash));
            assertFalse(encoder.matches("a-long-new-password", hash));
        }
    }

    @Test
    void ssoCreationStillRejectsInvalidAccountDefinitions() throws Exception {
        ssoProperty("true");
        mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER.replace("alice1", "short")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.username").isNotEmpty());
        verify(jdbc, never()).queryForObject(startsWith("insert into app_user"), eq(Long.class), any(Object[].class));
    }

    @Test
    void passwordFreeCreationCanLoginWithAAndKeepAnAuthenticatedSession() throws Exception {
        int created = 0;
        for (String mode : List.of("true", "false")) {
            ssoProperty(mode);
            mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(MAINTAINER.replace("\"password\":\"a-long-new-password\",", "")))
                    .andExpect(status().isCreated());
            var args = ArgumentCaptor.forClass(Object[].class);
            verify(jdbc, times(++created)).queryForObject(startsWith("insert into app_user"), eq(Long.class), args.capture());

            var rs = mock(ResultSet.class);
            when(rs.getLong("id")).thenReturn(7L);
            when(rs.getString("username")).thenReturn("alice1");
            when(rs.getString("password_hash")).thenReturn((String) args.getValue()[1]);
            when(rs.getBoolean("enabled")).thenReturn(true);
            when(rs.getBoolean("maintainer")).thenReturn(true);
            when(jdbc.query(startsWith("select id, username, password_hash"), any(RowMapper.class), eq("alice1")))
                    .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(rs, 0)));
            when(jdbc.queryForObject(contains("security_version = ?"), eq(Boolean.class), eq(7L), eq("alice1"), eq(0L)))
                    .thenReturn(true);

            var login = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"alice1\",\"password\":\"a\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("alice1"))
                    .andExpect(jsonPath("$.maintainer").value(true)).andReturn();
            var session = (org.springframework.mock.web.MockHttpSession) login.getRequest().getSession(false);
            assertNotNull(session);
            mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value("alice1"));
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"alice1\",\"password\":\"wrong\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void createsUsersWithoutSuppliedPasswordsWhenSsoPropertyIsFalse() throws Exception {
        ssoProperty("false");
        for (String definition : List.of(MAINTAINER.replace("a-long-new-password", ""),
                MAINTAINER.replace("\"a-long-new-password\"", "null"),
                MAINTAINER.replace("\"password\":\"a-long-new-password\",", ""))) {
            mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.password").doesNotExist())
                    .andExpect(jsonPath("$.passwordHash").doesNotExist());
        }
        var args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, times(3)).queryForObject(startsWith("insert into app_user"), eq(Long.class), args.capture());
        for (Object[] values : args.getAllValues()) {
            String hash = (String) values[1];
            assertNotNull(hash);
            assertTrue(hash.startsWith("$2"));
            assertFalse(encoder.matches("", hash));
            assertTrue(encoder.matches("a", hash));
            assertFalse(encoder.matches("a-long-new-password", hash));
        }
        verify(jdbc, times(3)).update("insert into maintainer_database(user_id, database_id) values (?, ?)", 7L, 2L);
    }

    @Test
    void explicitPasswordsArePreservedWhenSsoPropertyIsFalse() throws Exception {
        ssoProperty("false");
        mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER)).andExpect(status().isCreated());
        var args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(startsWith("insert into app_user"), eq(Long.class), args.capture());
        assertTrue(encoder.matches("a-long-new-password", (String) args.getValue()[1]));
        assertFalse(encoder.matches("a", (String) args.getValue()[1]));
    }

    @Test
    void requiresPasswordsWhenSsoPropertyIsMissingOrInvalid() throws Exception {
        for (String value : List.of("", "invalid")) {
            if (value.isEmpty()) ssoProperty();
            else ssoProperty(value);
            for (String definition : List.of(MAINTAINER.replace("a-long-new-password", ""),
                    MAINTAINER.replace("\"a-long-new-password\"", "null"),
                    MAINTAINER.replace("\"password\":\"a-long-new-password\",", ""))) {
                mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(definition))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.password").isNotEmpty());
            }
        }
        verify(jdbc, never()).queryForObject(startsWith("insert into app_user"), eq(Long.class), any(Object[].class));
    }

    @Test
    void editsWithoutPasswordsPreserveExistingHashesWhenSsoPropertyIsFalse() throws Exception {
        ssoProperty("false");
        mvc.perform(put("/api/admin/users/7").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(MAINTAINER.replace("\"password\":\"a-long-new-password\",", "")))
                .andExpect(status().isOk());
        verify(jdbc, never()).update(startsWith("update app_user set password_hash"), any(Object[].class));
        verify(jdbc).update(contains("update app_user set username"), eq("alice1"), eq(false), eq(true), eq(7L));
    }

    @Test
    void createsAMaintainerWithAnEncodedPasswordAndAssignedDatabases() throws Exception {
        mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("MAINTAINER"))
                .andExpect(jsonPath("$.databaseIds[0]").value(2)).andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        var args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(startsWith("insert into app_user"), eq(Long.class), args.capture());
        assertTrue(encoder.matches("a-long-new-password", (String) args.getValue()[1]));
        assertEquals(false, args.getValue()[2]);
        assertEquals(true, args.getValue()[3]);
        verify(jdbc).queryForObject("select set_config('app.changed_by', ?, true)", String.class, "root");
        verify(jdbc).update("insert into maintainer_database(user_id, database_id) values (?, ?)", 7L, 2L);
        verify(jdbc, never()).update(startsWith("insert into query_access"), any(Object[].class));
    }

    @Test
    void editsCanRetainOrResetPasswordsAndClearMaintainerScopeWithoutChangingGrants() throws Exception {
        ssoProperty("true");
        mvc.perform(put("/api/admin/users/7").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER.replace("a-long-new-password", "")))
                .andExpect(status().isOk());
        verify(jdbc, never()).update(startsWith("update app_user set password_hash"), any(Object[].class));
        mvc.perform(put("/api/admin/users/7").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER.replace("MAINTAINER", "USER").replace("[2]", "[]")))
                .andExpect(status().isOk());
        verify(jdbc).update(eq("update app_user set password_hash = ? where id = ?"), anyString(), eq(7L));
        verify(jdbc, times(2)).update("delete from maintainer_database where user_id = ?", 7L);
        verify(jdbc, never()).update(startsWith("delete from query_access"), any(Object[].class));
        verify(jdbc, never()).update(startsWith("update app_user set enabled"), any(Object[].class));
    }

    @Test
    void sixCharacterCredentialsAreAcceptedOnCreateAndUpdate() throws Exception {
        String definition = MAINTAINER.replace("a-long-new-password", "abc123");
        for (var request : List.of(post("/api/admin/users"), put("/api/admin/users/7"))) {
            mvc.perform(request.with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().is2xxSuccessful());
        }
    }

    @Test
    void fiveCharacterCredentialsAreRejectedOnCreateAndUpdate() throws Exception {
        for (String invalid : List.of(MAINTAINER.replace("alice1", "alice"),
                MAINTAINER.replace("a-long-new-password", "short"))) {
            for (var request : List.of(post("/api/admin/users"), put("/api/admin/users/7"))) {
                mvc.perform(request.with(user("root").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(invalid))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isNotEmpty());
            }
        }
        verify(jdbc, never()).queryForObject(startsWith("insert into app_user"), eq(Long.class), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void invalidAccountsAreRejectedWithoutMutatingData() throws Exception {
        for (String invalid : List.of(MAINTAINER.replace("alice1", "bad name"), MAINTAINER.replace("a-long-new-password", "short"),
                MAINTAINER.replace("a-long-new-password", "é".repeat(40)), MAINTAINER.replace("MAINTAINER", "USER"),
                MAINTAINER.replace("[2]", "[2,2]"), MAINTAINER.replace("[2]", "[null]"))) {
            mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isNotEmpty());
        }
        verify(jdbc, never()).queryForObject(startsWith("insert into app_user"), eq(Long.class), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void duplicateUsernamesReturnASafeConflict() throws Exception {
        when(jdbc.queryForObject(startsWith("insert into app_user"), eq(Long.class), any(Object[].class)))
                .thenThrow(duplicateConstraint("app_user_username_key"));
        when(jdbc.update(contains("update app_user set username"), any(Object[].class)))
                .thenThrow(duplicateConstraint("app_user_username_key"));
        for (var request : List.of(post("/api/admin/users"), put("/api/admin/users/7"))) {
            mvc.perform(request.with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("This username is already in use"));
        }
    }

    @Test
    void otherUniqueViolationsAreNotReportedAsDuplicateUsernames() throws Exception {
        for (var conflict : List.of(duplicateConstraint("app_user_pkey"),
                duplicateConstraint("user_status_history_pkey"), new DuplicateKeyException("private catalog detail"))) {
            when(jdbc.queryForObject(startsWith("insert into app_user"), eq(Long.class), any(Object[].class)))
                    .thenThrow(conflict);
            mvc.perform(post("/api/admin/users").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(
                            "Unable to save user because of a database conflict. Contact an administrator."));
        }
    }

    private DuplicateKeyException duplicateConstraint(String constraint) {
        var details = new ServerErrorMessage("SERROR\0C23505\0n" + constraint + "\0Mprivate catalog detail\0");
        return new DuplicateKeyException("private catalog detail", new PSQLException(details));
    }

    @Test
    void statusChangesSetTheAuditActorAndRepeatedRequestsDoNotCreateTransitions() throws Exception {
        mvc.perform(put("/api/admin/users/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isNoContent());
        verify(jdbc, never()).update(startsWith("update app_user set enabled"), any(Object[].class));
        mvc.perform(put("/api/admin/users/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isNoContent());
        verify(jdbc).update("update app_user set enabled = ? where id = ?", false, 7L);
        lockUser("alice", false);
        mvc.perform(put("/api/admin/users/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isNoContent());
        verify(jdbc).update("update app_user set enabled = ? where id = ?", true, 7L);
        verify(jdbc, times(3)).queryForObject("select set_config('app.changed_by', ?, true)", String.class, "root");
    }

    @Test
    void administratorsCannotDisableOrDemoteThemselvesAndStatusIsRequired() throws Exception {
        lockUser("root", true);
        mvc.perform(put("/api/admin/users/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isConflict());
        mvc.perform(put("/api/admin/users/7").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(MAINTAINER)).andExpect(status().isConflict());
        mvc.perform(put("/api/admin/users/7/enabled").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void historyExposesIntervalsActorsAndMigrationBaselines() throws Exception {
        var start = OffsetDateTime.parse("2026-12-01T10:00:00Z");
        var end = start.plusDays(2);
        when(jdbc.query(contains("lead(changed_at)"), any(RowMapper.class), eq(7L))).thenReturn(List.of(
                new UserManagementController.StatusPeriod(1, true, start, end, null, "MIGRATION"),
                new UserManagementController.StatusPeriod(2, false, end, null, "root", "STATUS_CHANGED")));
        mvc.perform(get("/api/admin/users/7/history").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].source").value("MIGRATION"))
                .andExpect(jsonPath("$[0].until").isNotEmpty()).andExpect(jsonPath("$[1].enabled").value(false))
                .andExpect(jsonPath("$[1].changedBy").value("root")).andExpect(jsonPath("$[1].until").isEmpty());
    }

    @Test
    void maintainersCanCreateQueriesAndChangeGrantsOnlyInsideTheirScope() throws Exception {
        maintainer(true);
        when(jdbc.queryForList(contains("select c.id from color c"), eq(Long.class), eq(2L))).thenReturn(List.of(1L));
        when(jdbc.queryForObject(startsWith("insert into saved_query"), eq(Long.class), any(Object[].class))).thenReturn(301L);
        mvc.perform(post("/api/admin/queries").with(user("boss").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(QUERY)).andExpect(status().isCreated());
        mvc.perform(put("/api/admin/users/7/queries/301").with(user("boss").roles("MAINTAINER")).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/admin/users/7/queries/301").with(user("boss").roles("MAINTAINER")).with(csrf()))
                .andExpect(status().isNoContent());
        maintainer(false);
        mvc.perform(post("/api/admin/queries").with(user("boss").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(QUERY)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/queries/301").with(user("boss").roles("MAINTAINER"))).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/queries/301").with(user("boss").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(QUERY)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/queries/301/enabled").with(user("boss").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/users/7/queries/301").with(user("boss").roles("MAINTAINER")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/users/7/queries/301").with(user("boss").roles("MAINTAINER")).with(csrf()))
                .andExpect(status().isForbidden());
        verify(jdbc, times(1)).queryForObject(startsWith("insert into saved_query"), eq(Long.class), any(Object[].class));
    }

    @Test
    void maintainerCatalogAndAssignmentReadsUseDatabaseScopeAndRevocationIsRechecked() throws Exception {
        maintainer(true);
        mvc.perform(get("/api/admin/catalog").with(user("boss").roles("MAINTAINER"))).andExpect(status().isOk());
        verify(jdbc, times(2)).query(contains("maintainer_database"), any(RowMapper.class), eq(false), eq("boss"));
        mvc.perform(get("/api/admin/users/7/queries").with(user("boss").roles("MAINTAINER"))).andExpect(status().isOk());
        verify(jdbc).queryForList(contains("maintainer_database"), eq(Long.class), eq(7L), eq("boss"));
        when(jdbc.queryForObject(contains("and enabled and maintainer"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        mvc.perform(get("/api/admin/catalog").with(user("boss").roles("MAINTAINER"))).andExpect(status().isForbidden());
    }

    @Test
    void maintainersCanEditAndEnableQueriesButCannotMoveThemOutsideTheirDatabases() throws Exception {
        maintainer(true);
        mvc.perform(put("/api/admin/queries/301").with(user("boss").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(QUERY)).andExpect(status().isNoContent());
        mvc.perform(put("/api/admin/queries/301/enabled").with(user("boss").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isNoContent());
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), eq(1L))).thenReturn(false);
        mvc.perform(put("/api/admin/queries/301").with(user("boss").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(QUERY.replace("\"databaseId\":2", "\"databaseId\":1")))
                .andExpect(status().isForbidden());
        verify(jdbc, times(1)).update(startsWith("update saved_query set database_id"), any(Object[].class));
        verify(jdbc, times(1)).update("delete from query_parameter where query_id = ?", 301L);
    }

    @Test
    void accountVersionsInvalidateExistingSessionsAndIdentityIncludesMaintainers() throws Exception {
        var principal = new SecurityConfiguration.AccountUser(User.withUsername("alice").password("unused").roles("MAINTAINER").build(), 7, 3);
        when(jdbc.queryForObject(contains("security_version = ?"), eq(Boolean.class), eq(7L), eq("alice"), eq(3L)))
                .thenReturn(true, false);
        mvc.perform(get("/api/auth/me").with(user(principal))).andExpect(status().isOk())
                .andExpect(jsonPath("$.maintainer").value(true)).andExpect(jsonPath("$.admin").value(false))
                .andExpect(jsonPath("$.manager").doesNotExist());
        mvc.perform(get("/api/auth/me").with(user(principal))).andExpect(status().isUnauthorized());
    }

    @Test
    void loginUsesMaintainerAuthoritiesAndCapabilityForMaintainersAndAdministrators() throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(7L);
        when(rs.getString("username")).thenReturn("alice");
        when(rs.getString("password_hash")).thenReturn(encoder.encode("a-long-new-password"));
        when(rs.getBoolean("enabled")).thenReturn(true);
        when(jdbc.query(startsWith("select id, username, password_hash"), any(RowMapper.class), eq("alice")))
                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(rs, 0)));
        for (var role : UserManagementController.Role.values()) {
            when(rs.getBoolean("admin")).thenReturn(role == UserManagementController.Role.ADMIN);
            when(rs.getBoolean("maintainer")).thenReturn(role == UserManagementController.Role.MAINTAINER);
            var principal = new SecurityConfiguration().users(jdbc).loadUserByUsername("alice");
            assertEquals(role != UserManagementController.Role.USER, principal.getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals("ROLE_MAINTAINER")));
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"alice\",\"password\":\"a-long-new-password\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.maintainer").value(role != UserManagementController.Role.USER))
                    .andExpect(jsonPath("$.admin").value(role == UserManagementController.Role.ADMIN))
                    .andExpect(jsonPath("$.manager").doesNotExist());
        }
    }
}
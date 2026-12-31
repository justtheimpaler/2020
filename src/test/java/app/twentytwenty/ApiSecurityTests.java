package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest({AuthController.class, SsoLoginController.class, QueryController.class, AppConfigurationController.class})
@Import(SecurityConfiguration.class)
class ApiSecurityTests {
    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder encoder;
    @Value("${app.version}") String appVersion;
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean CatalogRepository catalog;
    @MockitoBean QueryService queries;
    @MockitoBean ExportService exports;
    @MockitoBean EmailService emails;
    @MockitoBean AppProperties properties;

    private MockHttpServletRequestBuilder csrfPost(String url) throws Exception {
        var response = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        var cookie = response.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie);
        return post(url).cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue());
    }

    @Test
    void requiresAuthenticationForCatalog() throws Exception {
        mvc.perform(get("/api/queries")).andExpect(status().isUnauthorized());
        verifyNoInteractions(catalog);
    }

    @Test
    void appBadgeIsPublicAndReadsThePropertyTable() throws Exception {
        when(jdbc.queryForList("select value from property where name = ?", String.class, "APP_BADGE"))
                .thenReturn(List.of(" DEMO "));
        mvc.perform(get("/api/config/badge")).andExpect(status().isOk())
                .andExpect(jsonPath("$.badge").value("DEMO"));

        when(jdbc.queryForList("select value from property where name = ?", String.class, "APP_BADGE"))
                .thenReturn(List.of());
        mvc.perform(get("/api/config/badge")).andExpect(status().isOk())
                .andExpect(jsonPath("$.badge").value(""));
    }

    @Test
    void appVersionIsPublicAndUsesTheMavenProjectVersion() throws Exception {
        mvc.perform(get("/api/config/version")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(appVersion));
    }

    @Test
    void rejectsLoginAndExecutionWithoutCsrf() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"alice\",\"password\":\"password\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/queries/101/preview").with(user("alice"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"parameters\":{}}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(jdbc, queries);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void browserCsrfCookieLoginSessionAndLogoutWorkTogether() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), eq("alice"))).thenReturn(List.of(
                User.withUsername("alice").password(encoder.encode("long-test-password")).roles("USER").build()));
        var csrfResponse = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty()).andReturn();
        var cookie = csrfResponse.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie);
        var login = mvc.perform(post("/api/auth/login").cookie(cookie)
                .header("X-XSRF-TOKEN", cookie.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"alice\",\"password\":\"long-test-password\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("alice")).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(session);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"));
        mvc.perform(csrfPost("/api/auth/logout").session(session)).andExpect(status().isNoContent());
        assertTrue(session.isInvalid());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

//    @Test
//    @SuppressWarnings({"unchecked", "rawtypes"})
//    void ssoImpersonationIsAdminOnlyCsrfProtectedAuditedAndRedirectsAsTarget() throws Exception {
//        when(jdbc.queryForObject(contains("where username = ? and enabled and admin"), eq(Boolean.class), eq("root")))
//                .thenReturn(true);
//        when(jdbc.queryForList("select value from property where name = ?", String.class, "SSO_ENABLED"))
//                .thenReturn(List.of(" true "));
//        var rs = mock(java.sql.ResultSet.class);
//        when(rs.getLong("id")).thenReturn(9L);
//        when(rs.getString("username")).thenReturn("target");
//        when(rs.getString("password_hash")).thenReturn("unused-hash");
//        when(rs.getBoolean("admin")).thenReturn(false);
//        when(rs.getBoolean("maintainer")).thenReturn(true);
//        when(rs.getLong("security_version")).thenReturn(4L);
//        when(jdbc.query(startsWith("select id, username, password_hash"), any(RowMapper.class), eq("target")))
//                .thenAnswer(invocation -> List.of(invocation.<RowMapper<?>>getArgument(1).mapRow(rs, 0)));
//        when(jdbc.queryForObject(contains("security_version = ?"), eq(Boolean.class), eq(9L), eq("target"), eq(4L)))
//                .thenReturn(true);
//
//        mvc.perform(post("/ssologin").with(user("root").roles("ADMIN")).param("username", "target"))
//                .andExpect(status().isForbidden());
//        var response = mvc.perform(csrfPost("/ssologin").with(user("root").roles("ADMIN"))
//                        .param("username", "target"))
//                .andExpect(status().isFound()).andExpect(redirectedUrl("/")).andReturn();
//        var session = (MockHttpSession) response.getRequest().getSession(false);
//        assertNotNull(session);
//        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
//                .andExpect(jsonPath("$.username").value("target"))
//                .andExpect(jsonPath("$.maintainer").value(true)).andExpect(jsonPath("$.admin").value(false));
//        verify(jdbc).query(startsWith("select id, username, password_hash"), any(RowMapper.class), eq("target"));
//    }

//    @Test
//    void ssoImpersonationRequiresAdminEnabledSsoAndEnabledTarget() throws Exception {
//        when(jdbc.queryForObject(contains("where username = ? and enabled and admin"), eq(Boolean.class), eq("root")))
//                .thenReturn(true, true);
//        when(jdbc.queryForObject(contains("where username = ? and enabled and admin"), eq(Boolean.class), eq("alice")))
//                .thenReturn(false);
//        when(jdbc.queryForList("select value from property where name = ?", String.class, "SSO_ENABLED"))
//                .thenReturn(List.of("false"), List.of("true"));
//
//        mvc.perform(csrfPost("/ssologin").with(user("root").roles("ADMIN")).param("username", "target"))
//                .andExpect(status().isNotFound());
//        mvc.perform(csrfPost("/ssologin").with(user("alice").roles("ADMIN")).param("username", "target"))
//                .andExpect(status().isForbidden());
//        when(jdbc.query(startsWith("select id, username, password_hash"), any(RowMapper.class), eq("target")))
//                .thenReturn(List.of());
//        mvc.perform(csrfPost("/ssologin").with(user("root").roles("ADMIN")).param("username", "target"))
//                .andExpect(status().isNotFound());
//    }

//    @Test
//    void onlyEnabledAdministratorsCanUseSsoImpersonation() throws Exception {
//        mvc.perform(get("/ssologin").param("username", "target"))
//                .andExpect(status().isMethodNotAllowed());
//        mvc.perform(post("/ssologin").with(user("alice").roles("USER")).param("username", "target"))
//                .andExpect(status().isForbidden());
//        verify(jdbc, never()).queryForList("select value from property where name = ?", String.class, "SSO_ENABLED");
//    }

    @Test
    void catalogOnlyExposesSafeQueryCards() throws Exception {
        var card = new QueryCard(101, "Accounts", "Balances", new Actions(true, true, false, false), true, "0 0 8 * * ?", List.of());
        var interactive = new QueryCard(102, "Transactions", "Filter by amount",
                new Actions(true, false, false, false), false, null,
                List.of(new Parameter(1, "amount", "Amount", ParameterType.NUMERIC, true, null, 20, null, null)));
        when(catalog.groups("alice")).thenReturn(List.of(new DatabaseGroup(1, "Accounting", List.of(card, interactive),
                "#30343b", "#f6b26b", "#fff8f0")));
        mvc.perform(get("/api/queries").with(user("alice").roles("QUERY USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Accounting"))
                .andExpect(jsonPath("$[0].foregroundColor").value("#30343b"))
                .andExpect(jsonPath("$[0].backgroundColor").value("#f6b26b"))
                .andExpect(jsonPath("$[0].accentColor").value("#fff8f0"))
                .andExpect(jsonPath("$[0].queries[0].actions.preview").value(true))
                .andExpect(jsonPath("$[0].queries[0].actions.csv").value(true))
                .andExpect(jsonPath("$[0].queries[0].actions.xlsx").value(true))
                .andExpect(jsonPath("$[0].queries[0].actions.email").value(true))
                .andExpect(jsonPath("$[0].queries[0].scheduled").value(true))
                .andExpect(jsonPath("$[0].queries[0].cronSchedule").value("0 0 8 * * ?"))
                .andExpect(jsonPath("$[0].queries[0].automated").doesNotExist())
                .andExpect(jsonPath("$[0].queries[0].parameters").isEmpty())
                .andExpect(jsonPath("$[0].queries[1].scheduled").value(false))
                .andExpect(jsonPath("$[0].queries[1].actions.preview").value(true))
                .andExpect(jsonPath("$[0].queries[1].actions.csv").value(true))
                .andExpect(jsonPath("$[0].queries[1].actions.xlsx").value(true))
                .andExpect(jsonPath("$[0].queries[1].actions.email").value(false))
                .andExpect(jsonPath("$[0].queries[1].parameters[0].name").value("amount"))
                .andExpect(jsonPath("$[0].queries[0].sql").doesNotExist())
                .andExpect(jsonPath("$[0].queries[1].sql").doesNotExist())
                .andExpect(jsonPath("$[0].configCode").doesNotExist());
    }

    @Test
    void maintainerQueryCatalogRequiresAndUsesAValidatedActiveTeam() throws Exception {
        mvc.perform(get("/api/queries").with(user("alice").roles("MAINTAINER")))
                .andExpect(status().isPreconditionRequired());
        verifyNoInteractions(catalog);

        when(jdbc.queryForObject(contains("t.id = ?"), eq(Boolean.class), eq("alice"), eq(3L))).thenReturn(true);
        when(catalog.groups("alice", 3L)).thenReturn(List.of());
        mvc.perform(get("/api/queries").with(user("alice").roles("MAINTAINER")).header("X-Active-Team", "3"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        verify(catalog).groups("alice", 3L);

        when(jdbc.queryForObject(contains("t.id = ?"), eq(Boolean.class), eq("alice"), eq(4L))).thenReturn(false);
        mvc.perform(get("/api/queries").with(user("alice").roles("MAINTAINER")).header("X-Active-Team", "4"))
                .andExpect(status().isForbidden());
    }

    @Test
    void disabledAndUnauthorizedQueriesCannotBeDownloaded() throws Exception {
        when(queries.authorize("alice", 101, Action.XLSX)).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Query disabled or not accessible"));
        when(queries.authorize("alice", 999, Action.CSV)).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Not accessible"));
        mvc.perform(csrfPost("/api/queries/101/xlsx").with(user("alice").roles("QUERY USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"parameters\":{}}"))
                .andExpect(status().isNotFound());
        mvc.perform(csrfPost("/api/queries/999/csv").with(user("alice").roles("QUERY USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"parameters\":{}}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(exports);
    }

    @Test
    void emailActionConfirmsQueueSubmissionNotDelivery() throws Exception {
        var query = new SavedQuery(101, 1, "Accounting", "Accounts", "Balances", "select 1",
                new Actions(true, true, true, true), true, "0 0 8 * * ?", 100, "reports@example.com", "Daily", List.of());
        var result = new Result(List.of("amount"), List.of(List.of(12)), true);
        when(queries.authorize("alice", 101, Action.EMAIL)).thenReturn(query);
        when(queries.execute(eq(query), eq(Action.EMAIL), anyMap())).thenReturn(result);
        when(emails.queue(query, result)).thenReturn(42L);

        mvc.perform(csrfPost("/api/queries/101/email").with(user("alice").roles("QUERY USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"parameters\":{}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailId").value(42))
                .andExpect(jsonPath("$.message").value("Email queued for delivery to the configured recipients"))
                .andExpect(jsonPath("$.truncated").value(true));
        verify(emails).queue(query, result);
    }

    @Test
    void emailQueueFailureDoesNotReturnSuccessOrLeakConnectionDetails() throws Exception {
        var query = new SavedQuery(101, 1, "Accounting", "Accounts", "Balances", "select 1",
                new Actions(true, true, true, true), true, "0 0 8 * * ?", 100, "reports@example.com", "Daily", List.of());
        var result = new Result(List.of(), List.of(), false);
        when(queries.authorize("alice", 101, Action.EMAIL)).thenReturn(query);
        when(queries.execute(eq(query), eq(Action.EMAIL), anyMap())).thenReturn(result);
        when(emails.queue(query, result)).thenThrow(new DataAccessResourceFailureException("private connection details"));

        mvc.perform(csrfPost("/api/queries/101/email").with(user("alice").roles("QUERY USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"parameters\":{}}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.emailId").doesNotExist())
                .andExpect(jsonPath("$.message").value("The database operation failed or timed out. Contact an administrator."));
    }

    @Test
    void nonScheduledQueriesNeverQueueAMessage() throws Exception {
        var query = new SavedQuery(101, 1, "Accounting", "Test", "", "select 1",
                new Actions(true, true, true, true), false, null, 100, "reports@example.com", null, List.of());
        when(catalog.authorized("alice", 101)).thenReturn(query);
        var authorization = new QueryService(catalog, new ParameterValidator(), null, properties, mock(QueryExecutionLog.class));
        when(queries.authorize("alice", 101, Action.EMAIL))
                .thenAnswer(invocation -> authorization.authorize("alice", 101, Action.EMAIL));
        mvc.perform(csrfPost("/api/queries/101/email").with(user("alice").roles("QUERY USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"parameters\":{}}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(emails);
    }

    @Test
    void validationErrorsReturnFieldMessages() throws Exception {
        var query = new SavedQuery(101, 1, "Accounting", "Test", "Test", "select :amount",
                new Actions(true, true, true, false), false, null, 100, null, null, List.of());
        when(queries.authorize("alice", 101, Action.PREVIEW)).thenReturn(query);
        when(queries.execute(eq(query), eq(Action.PREVIEW), anyMap())).thenThrow(
                new ParameterValidator.InvalidParameters(Map.of("amount", "This parameter is required")));
        mvc.perform(csrfPost("/api/queries/101/preview").with(user("alice").roles("QUERY USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"parameters\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").value("This parameter is required"));
    }
}
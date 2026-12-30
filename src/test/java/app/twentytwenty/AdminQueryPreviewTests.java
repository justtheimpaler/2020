package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminQueryPreviewController.class)
@Import(SecurityConfiguration.class)
class AdminQueryPreviewTests {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean QueryService queries;

    private static final String DEFINITION = """
            {"databaseId":2,"title":"Unsaved clients","sql":"select :vip","scheduled":false,"previewLimit":12,
             "parameters":[{"name":"vip","label":"VIP only","type":"BOOLEAN","required":true}]}
            """;
    private static final Result RESULT = new Result(List.of("vip"), List.of(List.of(false)), false);

    private static String request(String definition) {
        return "{\"definition\":" + definition + ",\"parameters\":{\"vip\":\"false\"}}";
    }

    @BeforeEach
    void setup() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(true);
        when(jdbc.queryForList(contains("select title"), eq(String.class), eq(2L))).thenReturn(List.of("Sales"));
        when(queries.execute(any(), eq(Action.PREVIEW), any())).thenReturn(RESULT);
    }

    @Test
    void previewEndpointsRequireManagementAccessAndCsrf() throws Exception {
        for (String endpoint : List.of("/api/admin/queries/preview/validate", "/api/admin/queries/preview")) {
            String body = endpoint.endsWith("validate") ? DEFINITION : request(DEFINITION);
            mvc.perform(post(endpoint).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post(endpoint).with(user("alice")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
            mvc.perform(post(endpoint).with(user("root").roles("ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(jdbc, queries);
    }

    @Test
    void validatesDefinitionsBeforePromptingWithoutExecutingOrSaving() throws Exception {
        mvc.perform(post("/api/admin/queries/preview/validate").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("vip"))
                .andExpect(jsonPath("$[0].type").value("BOOLEAN"));
        verifyNoInteractions(queries);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void previewsSingleChoiceParametersWithTheirConfiguredValues() throws Exception {
        String definition = DEFINITION.replace("\"type\":\"BOOLEAN\"",
                "\"type\":\"STRING_SELECT_ONE_RADIO\",\"optionValues\":\"Open,Closed\"");
        mvc.perform(post("/api/admin/queries/preview/validate").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].optionValues").value("Open,Closed"));
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"definition\":" + definition + ",\"parameters\":{\"vip\":\"Closed\"}}"))
                .andExpect(status().isOk());
        var captured = org.mockito.ArgumentCaptor.forClass(SavedQuery.class);
        verify(queries).execute(captured.capture(), eq(Action.PREVIEW), eq(Map.of("vip", "Closed")));
        assertEquals(ParameterType.STRING_SELECT_ONE_RADIO, captured.getValue().parameters().getFirst().type());
        assertEquals("Open,Closed", captured.getValue().parameters().getFirst().optionValues());
    }

    @Test
    void previewsYearParametersWithDefaultBounds() throws Exception {
        String definition = DEFINITION.replace("\"type\":\"BOOLEAN\"", "\"type\":\"YEAR\"");
        mvc.perform(post("/api/admin/queries/preview/validate").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].minimum").value(1900))
                .andExpect(jsonPath("$[0].maximum").value(2100));
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"definition\":" + definition + ",\"parameters\":{\"vip\":\"2026\"}}"))
                .andExpect(status().isOk());

        var captured = org.mockito.ArgumentCaptor.forClass(SavedQuery.class);
        verify(queries).execute(captured.capture(), eq(Action.PREVIEW), eq(Map.of("vip", "2026")));
        assertEquals(DEFAULT_YEAR_MINIMUM, captured.getValue().parameters().getFirst().minimum());
        assertEquals(DEFAULT_YEAR_MAXIMUM, captured.getValue().parameters().getFirst().maximum());
    }

    @Test
    void executesCurrentDraftThroughTheExistingPreviewServiceWithoutSavingOrGrantingAccess() throws Exception {
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request(DEFINITION)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0][0]").value(false));
        var captured = org.mockito.ArgumentCaptor.forClass(SavedQuery.class);
        verify(queries).execute(captured.capture(), eq(Action.PREVIEW), eq(Map.of("vip", "false")));
        var draft = captured.getValue();
        assertEquals(0, draft.id());
        assertEquals(2L, draft.databaseId());
        assertEquals("Sales", draft.databaseTitle());
        assertEquals("select :vip", draft.sql());
        assertEquals(12, draft.previewLimit());
        assertEquals(ParameterType.BOOLEAN, draft.parameters().getFirst().type());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(jdbc, never()).queryForObject(startsWith("insert"), eq(Long.class), any(Object[].class));
        verify(queries, never()).authorize(anyString(), anyLong(), any());
    }

    @Test
    void rejectsMalformedDefinitionsAtBothStagesBeforeExecuting() throws Exception {
        for (String definition : List.of(
                DEFINITION.replace(":vip", ":missing"),
                DEFINITION.replace("select :vip", "select ?"),
                DEFINITION.replace("select :vip", "delete from clients"),
                DEFINITION.replace("\"previewLimit\":12", "\"previewLimit\":0"),
                DEFINITION.replace("\"label\":\"VIP only\"", "\"label\":\" \""),
                DEFINITION.replace("\"type\":\"BOOLEAN\"", "\"type\":null"),
                DEFINITION.replace("\"required\":true", "\"required\":true,\"maxLength\":3"),
                DEFINITION.replace("\"type\":\"BOOLEAN\"", "\"type\":\"STRING\",\"pattern\":\"[\""),
                DEFINITION.replace("\"type\":\"BOOLEAN\"", "\"type\":\"NUMERIC\",\"minimum\":5,\"maximum\":2"),
                DEFINITION.replace("\"scheduled\":false", "\"scheduled\":true"),
                DEFINITION.replace("\"type\":\"BOOLEAN\"", "\"type\":\"DATE_RANGE\"")
                        .replace("select :vip", "select :vip_from"),
                DEFINITION.replace("\"type\":\"BOOLEAN\"", "\"type\":\"DATE_RANGE\"")
                        .replace("select :vip", "select :vip_from, :vip_to")
                        .replace("\"required\":true}]", "\"required\":true},{\"name\":\"vip_from\",\"label\":\"Collision\",\"type\":\"DATE\",\"required\":true}]"),
                DEFINITION.replace("\"required\":true}]", "\"required\":true},{\"name\":\"vip\",\"label\":\"Duplicate\",\"type\":\"BOOLEAN\",\"required\":true}]"))) {
            mvc.perform(post("/api/admin/queries/preview/validate").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(definition))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isNotEmpty());
            mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(request(definition)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isNotEmpty());
        }
        verifyNoInteractions(queries);
    }

    @Test
    void scheduledDraftsCanBePreviewedWithoutTitleRecipientsOrSchedule() throws Exception {
        String definition = "{\"databaseId\":2,\"sql\":\"select 1\",\"scheduled\":true}";
        mvc.perform(post("/api/admin/queries/preview/validate").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(definition))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"definition\":" + definition + "}"))
                .andExpect(status().isOk());
        verify(queries).execute(argThat(query -> query.scheduled() && query.previewLimit() == 10000), eq(Action.PREVIEW), isNull());
    }

    @Test
    void maintainersAreRestrictedToDatabasesOwnedByTheirEnabledTeamAtBothStages() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.queryForObject(contains("t.id = ?"), eq(Boolean.class), eq("boss"), eq(3L))).thenReturn(true);
        when(jdbc.queryForObject(contains("d.id = ?"), eq(Boolean.class), eq("boss"), eq(2L), eq(3L))).thenReturn(true);
        mvc.perform(post("/api/admin/queries/preview").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request(DEFINITION))).andExpect(status().isOk());
        clearInvocations(queries);
        when(jdbc.queryForObject(contains("d.id = ?"), eq(Boolean.class), eq("boss"), eq(2L), eq(3L))).thenReturn(false);
        for (String endpoint : List.of("/api/admin/queries/preview/validate", "/api/admin/queries/preview")) {
            mvc.perform(post(endpoint).with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(endpoint.endsWith("validate") ? DEFINITION : request(DEFINITION)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Database is not assigned to this maintainer"));
        }
        when(jdbc.queryForList(contains("select title"), eq(String.class), eq(2L))).thenReturn(List.of());
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request(DEFINITION)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Select an enabled database"));
        verifyNoInteractions(queries);
    }

    @Test
    void revokedManagementAccessAndMissingDefinitionsAreRejected() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(false);
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request(DEFINITION))).andExpect(status().isForbidden());
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(true);
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.definition").exists());
        verifyNoInteractions(queries);
    }

    @Test
    void valueValidationErrorsAreNotReportedAsExecutionFailures() throws Exception {
        when(queries.execute(any(), any(), any())).thenThrow(new ParameterValidator.InvalidParameters(Map.of("vip", "Enter true or false")));
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request(DEFINITION)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.vip").value("Enter true or false"))
                .andExpect(jsonPath("$.executionError").doesNotExist());
    }

    @Test
    void executionErrorsReturnSqlDiagnosticsInsteadOfRows() throws Exception {
        when(queries.execute(any(), any(), any())).thenThrow(new BadSqlGrammarException("preview", "select :vip",
                new SQLException("ERROR: column vip does not exist\nPosition: 8", "42703")));
        mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request(DEFINITION)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.executionError").value(true))
                .andExpect(jsonPath("$.message").value("ERROR: column vip does not exist\nPosition: 8"))
                .andExpect(jsonPath("$.rows").doesNotExist());
    }

    @Test
    void connectionAndAuthenticationErrorsDoNotExposeInfrastructureDiagnostics() throws Exception {
        for (String state : List.of("08001", "28P01")) {
            doThrow(new DataAccessResourceFailureException("Connection failed",
                    new SQLException("sensitive connection details", state))).when(queries).execute(any(), any(), any());
            mvc.perform(post("/api/admin/queries/preview").with(user("root").roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(request(DEFINITION)))
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.executionError").value(true))
                    .andExpect(jsonPath("$.message").value("The query could not execute or timed out. Check the SQL and database connection."));
        }
    }
}

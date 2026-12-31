package app.twentytwenty;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TeamSummaryController.class)
@Import(SecurityConfiguration.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class TeamSummaryTests {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;

    @Test
    void requiresAnAuthenticatedMaintainerOrAdministrator() throws Exception {
        mvc.perform(get("/api/maintainer/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/maintainer/summary").with(user("viewer").roles("QUERY USER")))
                .andExpect(status().isForbidden());
        verify(jdbc).queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("viewer"));
        verify(jdbc).queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("viewer"));
    }

    @Test
    void returnsOnlyTeamsMaintainedByTheSignedInUser() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("maintainer"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("maintainer"))).thenReturn(true);
        when(jdbc.queryForObject(contains("t.id = ?"), eq(Boolean.class), eq("maintainer"), eq(3L))).thenReturn(true);
        when(jdbc.query(startsWith("select id, name, enabled from team where id = ?"), any(RowMapper.class), eq(3L)))
                .thenReturn(List.of());

        mvc.perform(get("/api/maintainer/summary").with(user("maintainer").roles("MAINTAINER")).header("X-Active-Team", "3"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        verify(jdbc).query(startsWith("select id, name, enabled from team where id = ?"), any(RowMapper.class), eq(3L));
    }

    @Test
    void requiresAnActiveTeamForMaintainerSummaryAndOffersTeamOptionsBeforeSelection() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("maintainer"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("maintainer"))).thenReturn(true);
        mvc.perform(get("/api/maintainer/summary").with(user("maintainer").roles("MAINTAINER")))
                .andExpect(status().isPreconditionRequired());
        when(jdbc.query(contains("select distinct t.id, t.name, t.enabled from team t"), any(RowMapper.class), eq("maintainer")))
                .thenReturn(List.of(new TeamSummaryController.TeamOption(3, "Analytics", true),
                        new TeamSummaryController.TeamOption(4, "Operations", true)));
        mvc.perform(get("/api/maintainer/summary/teams").with(user("maintainer").roles("MAINTAINER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Analytics"))
                .andExpect(jsonPath("$[1].name").value("Operations"));
    }

    @Test
    void administratorsCanSeeAllTeamSummaries() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("root"))).thenReturn(true);
        when(jdbc.query(startsWith("select id, name, enabled from team"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        mvc.perform(get("/api/maintainer/summary").with(user("root").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void includesTeamMaintainersAndQueryUsersWithTheirRoleTypes() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.query(startsWith("select id, name, enabled from team where id = ?"), any(RowMapper.class), eq(3L)))
                .thenReturn(List.of(new TeamSummaryController.TeamSummary(3, "Sales", true, List.of(), List.of(), List.of())));
        when(jdbc.query(startsWith("select id, title, enabled from \"database\""), any(RowMapper.class), eq(3L)))
                .thenReturn(List.of());
        when(jdbc.query(contains("string_agg(distinct r.role_type"), any(RowMapper.class), eq(3L)))
                .thenReturn(List.of(new TeamSummaryController.UserSummary(7, "alice", true, "TEAM MAINTAINER"),
                        new TeamSummaryController.UserSummary(8, "bob", false, "QUERY USER")));
        when(jdbc.query(contains("public.query_execution_log"), any(RowMapper.class), eq(3L))).thenReturn(List.of());

        when(jdbc.queryForObject(contains("t.id = ?"), eq(Boolean.class), eq("boss"), eq(3L))).thenReturn(true);
        mvc.perform(get("/api/maintainer/summary").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].users[0].username").value("alice"))
                .andExpect(jsonPath("$[0].users[0].roles").value("TEAM MAINTAINER"))
                .andExpect(jsonPath("$[0].users[1].username").value("bob"))
                .andExpect(jsonPath("$[0].users[1].roles").value("QUERY USER"))
                .andExpect(jsonPath("$[0].users[1].enabled").value(false));
        verify(jdbc).query(contains("string_agg(distinct r.role_type"), any(RowMapper.class), eq(3L));
    }
}

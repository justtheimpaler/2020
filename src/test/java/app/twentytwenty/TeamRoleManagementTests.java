package app.twentytwenty;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.ResultSet;
import java.time.LocalDateTime;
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

@WebMvcTest({TeamManagementController.class, RoleGrantController.class})
@Import(SecurityConfiguration.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class TeamRoleManagementTests {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;

    @BeforeEach
    void admin() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(true);
        when(jdbc.queryForObject(startsWith("select id from \"user\" where username"), eq(Long.class), eq("root"))).thenReturn(1L);
    }

    @Test
    void bothManagementEndpointsAreAdministratorOnly() throws Exception {
        mvc.perform(get("/api/admin/teams")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/teams").with(user("maintainer").roles("MAINTAINER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/grants").with(user("reporter").roles("REPORTER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/grants").with(user("maintainer").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
        verify(jdbc, atLeastOnce()).queryForObject(anyString(), eq(Boolean.class), anyString());
    }

    @Test
    void reportEndpointsRequireAnActiveApplicationRole() throws Exception {
        mvc.perform(get("/api/queries").with(user("plain-user").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/queries").with(user("reporter").roles("REPORTER"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/queries").with(user("maintainer").roles("MAINTAINER"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/queries").with(user("admin").roles("ADMIN"))).andExpect(status().isNotFound());
    }

    @Test
    void createsAndUpdatesTeamsWithAuditActorAndDoesNotDeleteGrants() throws Exception {
        when(jdbc.queryForObject(startsWith("insert into team"), eq(Long.class), eq("Sales Team"), eq(1L), eq(true))).thenReturn(3L);
        when(jdbc.queryForObject(contains("from team where id = ?"), any(RowMapper.class), eq(3L)))
                .thenAnswer(invocation -> List.of(teamRow(invocation.getArgument(1), "Sales Team", true)).getFirst());
        mvc.perform(post("/api/admin/teams").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" Sales Team \",\"enabled\":true}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Sales Team"))
                .andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.createdBy").value(1));

        when(jdbc.queryForList(contains("from team where id = ? for update"), eq(Boolean.class), eq(3L))).thenReturn(List.of(true));
        when(jdbc.queryForObject(contains("from team where id = ?"), any(RowMapper.class), eq(3L)))
                .thenAnswer(invocation -> teamRow(invocation.getArgument(1), "Sales", false));
        mvc.perform(put("/api/admin/teams/3").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Sales\",\"enabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Sales"))
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.modifiedBy").value(1));
        verify(jdbc).update(contains("update team set name"), eq("Sales"), eq(false), eq(1L), eq(3L));
        verify(jdbc, never()).update(startsWith("delete from \"grant\""), any(Object[].class));
    }

    @Test
    void rejectsBlankTeamNamesBeforeWriting() throws Exception {
        mvc.perform(post("/api/admin/teams").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  \",\"enabled\":true}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").exists());
        verify(jdbc, never()).queryForObject(startsWith("insert into team"), eq(Long.class), any(Object[].class));
    }

    @Test
    void grantsEachSupportedRoleAndRequiresAnEnabledTeamForScopedRoles() throws Exception {
        when(jdbc.queryForList(contains("where id = ? for update"), eq(Long.class), eq(7L))).thenReturn(List.of(7L));
        when(jdbc.queryForList(contains("from team where id = ? and enabled for update"), eq(Long.class), eq(3L))).thenReturn(List.of(3L));
        when(jdbc.queryForObject(contains("is not distinct from ?"), eq(Boolean.class), eq(7L), eq("MAINTAINER"), eq(3L))).thenReturn(false);
        when(jdbc.queryForObject(contains("insert into \"grant\""), eq(Long.class), eq(7L), eq("MAINTAINER"), eq(3L))).thenReturn(11L);
        when(jdbc.queryForObject(contains("from \"grant\" g join \"user\" u"), any(RowMapper.class), eq(11L)))
                .thenAnswer(invocation -> grantRow(invocation.getArgument(1), 11L, 7L, "alice1", "MAINTAINER", 3L));
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"role\":\"MAINTAINER\",\"teamId\":3}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("MAINTAINER"))
                .andExpect(jsonPath("$.teamId").value(3));
        verify(jdbc).update("update \"user\" set security_version = security_version + 1 where id = ?", 7L);

        when(jdbc.queryForList(contains("from team where id = ? and enabled for update"), eq(Long.class), eq(9L))).thenReturn(List.of());
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"role\":\"REPORTER\",\"teamId\":9}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Select an enabled team"));
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"role\":\"REPORTER\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.teamId").exists());
    }

    @Test
    void preventsDuplicateGrantAndRecordsRevocationWithoutDeletingHistory() throws Exception {
        when(jdbc.queryForList(contains("where id = ? for update"), eq(Long.class), eq(7L))).thenReturn(List.of(7L));
        when(jdbc.queryForList(contains("from team where id = ? and enabled for update"), eq(Long.class), eq(3L))).thenReturn(List.of(3L));
        when(jdbc.queryForObject(contains("is not distinct from ?"), eq(Boolean.class), eq(7L), eq("REPORTER"), eq(3L))).thenReturn(true);
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"role\":\"REPORTER\",\"teamId\":3}"))
                .andExpect(status().isConflict());
        verify(jdbc, never()).queryForObject(contains("insert into \"grant\""), eq(Long.class), any(Object[].class));

        when(jdbc.query(contains("where g.id = ? for update"), any(RowMapper.class), eq(12L)))
                .thenAnswer(invocation -> List.of(grantRow(invocation.getArgument(1), 12L, 7L, "alice1", "REPORTER", 3L)));
        when(jdbc.query(contains("where g.id = ?\n"), any(RowMapper.class), eq(12L)))
                .thenAnswer(invocation -> List.of(grantRow(invocation.getArgument(1), 12L, 7L, "alice1", "REPORTER", 3L, true)));
        when(jdbc.queryForObject(contains("where g.id = ?"), any(RowMapper.class), eq(12L)))
                .thenAnswer(invocation -> grantRow(invocation.getArgument(1), 12L, 7L, "alice1", "REPORTER", 3L, true));
        mvc.perform(delete("/api/admin/grants/12").with(user("root").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revokedAt").isNotEmpty());
        verify(jdbc).update(contains("set revoked_at = current_timestamp"), eq(12L));
        verify(jdbc).update("update \"user\" set security_version = security_version + 1 where id = ?", 7L);
        verify(jdbc, never()).update(startsWith("delete from \"grant\""), any(Object[].class));
    }

    private Object teamRow(RowMapper mapper, String name, boolean enabled) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(3L);
        when(rs.getString("name")).thenReturn(name);
        when(rs.getBoolean("enabled")).thenReturn(enabled);
        when(rs.getObject("created_at", LocalDateTime.class)).thenReturn(LocalDateTime.parse("2026-12-01T10:00:00"));
        when(rs.getLong("created_by")).thenReturn(1L);
        when(rs.getObject("modified_at", LocalDateTime.class)).thenReturn(enabled ? null : LocalDateTime.parse("2026-12-02T10:00:00"));
        when(rs.getObject("modified_by", Long.class)).thenReturn(enabled ? null : 1L);
        return mapper.mapRow(rs, 0);
    }

    private Object grantRow(RowMapper mapper, long id, long userId, String username, String role, Long teamId) throws Exception {
        return grantRow(mapper, id, userId, username, role, teamId, false);
    }

    private Object grantRow(RowMapper mapper, long id, long userId, String username, String role, Long teamId,
                            boolean revoked) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(id);
        when(rs.getLong("user_id")).thenReturn(userId);
        when(rs.getString("username")).thenReturn(username);
        when(rs.getString("role")).thenReturn(role);
        when(rs.getObject("team_id", Long.class)).thenReturn(teamId);
        when(rs.getString("team_name")).thenReturn(teamId == null ? null : "Sales Team");
        when(rs.getObject("granted_at", LocalDateTime.class)).thenReturn(LocalDateTime.parse("2026-12-01T10:00:00"));
        when(rs.getObject("revoked_at", LocalDateTime.class)).thenReturn(revoked ? LocalDateTime.parse("2026-12-02T10:00:00") : null);
        return mapper.mapRow(rs, 0);
    }
}

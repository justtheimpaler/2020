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

@WebMvcTest({TeamManagementController.class, RoleGrantController.class, UserManagementController.class})
@Import(SecurityConfiguration.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class TeamRoleManagementTests {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;

    @BeforeEach
    void admin() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("root"))).thenReturn(true);
        when(jdbc.queryForObject(startsWith("select id from profile where username"), eq(Long.class), eq("root"))).thenReturn(1L);
        when(jdbc.queryForObject(contains("select team_id from profile"), eq(Long.class), anyLong())).thenReturn(3L);
    }

    @Test
    void teamManagementRemainsAdministratorOnlyWhileUnassignedUsersAreDenied() throws Exception {
        mvc.perform(get("/api/admin/teams")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/teams").with(user("maintainer").roles("MAINTAINER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/grants").with(user("query-user").roles("QUERY USER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/grants").with(user("maintainer").roles("MAINTAINER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"roleId\":31}"))
                .andExpect(status().isForbidden());
        verify(jdbc, atLeastOnce()).queryForObject(anyString(), eq(Boolean.class), anyString());
    }

    @Test
    void createsUsernameOnlyUsersIndependentlyWithinSelectedTeams() throws Exception {
        when(jdbc.queryForObject(contains("from team where id = ?"), eq(Boolean.class), anyLong())).thenReturn(true);
        when(jdbc.queryForObject(contains("from team where id = ? and enabled"), eq(Boolean.class), anyLong())).thenReturn(true);
        when(jdbc.query(startsWith("insert into \"user\""), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(77L), List.of());
        when(jdbc.queryForObject(contains("select id from \"user\" where username"), eq(Long.class), eq("shared1")))
                .thenReturn(77L);
        when(jdbc.queryForObject(startsWith("insert into profile(username, user_id, team_id"), eq(Long.class), any(Object[].class)))
                .thenReturn(7L, 8L);
        when(jdbc.queryForObject(contains("null::text as roles"), any(RowMapper.class), anyLong()))
                .thenAnswer(invocation -> new UserManagementController.TeamMember(invocation.getArgument(2, Long.class),
                        "shared1", true, null));

        mvc.perform(post("/api/admin/users/team?teamId=3").with(user("root").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"shared1\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("shared1"));
        mvc.perform(post("/api/admin/users/team?teamId=4").with(user("root").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"shared1\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("shared1"));

        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, times(2)).queryForObject(startsWith("insert into profile(username, user_id, team_id"),
                eq(Long.class), args.capture());
        org.junit.jupiter.api.Assertions.assertEquals(77L, args.getAllValues().getFirst()[1]);
        org.junit.jupiter.api.Assertions.assertEquals(77L, args.getAllValues().get(1)[1]);
        org.junit.jupiter.api.Assertions.assertEquals(3L, args.getAllValues().getFirst()[2]);
        org.junit.jupiter.api.Assertions.assertEquals(4L, args.getAllValues().get(1)[2]);
    }

    @Test
    void queryEndpointsRequireAnActiveApplicationRole() throws Exception {
        mvc.perform(get("/api/queries").with(user("plain-user").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/queries").with(user("query-user").roles("QUERY USER"))).andExpect(status().isNotFound());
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
    void assignsNamedRolesAndRequiresAnEnabledRole() throws Exception {
        when(jdbc.queryForList(contains("where id = ? for update"), eq(Long.class), eq(7L))).thenReturn(List.of(7L));
        when(jdbc.query(contains("where r.id = ? and r.enabled"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> List.of(roleTargetRow(invocation.getArgument(1), "TEAM MAINTAINER", 3L)));
        when(jdbc.queryForObject(contains("from \"grant\" where user_id = ? and role_id"),
                eq(Boolean.class), eq(7L), eq(31L))).thenReturn(false);
        when(jdbc.queryForObject(contains("insert into \"grant\""), eq(Long.class), eq(7L), eq(31L), eq("root"))).thenReturn(11L);
        when(jdbc.queryForObject(contains("from \"grant\" g join role r"), any(RowMapper.class), eq(11L)))
                .thenAnswer(invocation -> grantRow(invocation.getArgument(1), 11L, 7L, "alice1", 31L, "Sales Maintainer", "TEAM MAINTAINER", 3L));
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"roleId\":31}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.roleName").value("Sales Maintainer"))
                .andExpect(jsonPath("$.teamId").value(3));
        verify(jdbc).update("update profile set security_version = security_version + 1 where user_id = (select user_id from profile where id = ?)", 7L);

        when(jdbc.query(contains("where r.id = ? and r.enabled"), any(RowMapper.class), eq(32L))).thenReturn(List.of());
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"roleId\":32}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Select an enabled role for an enabled team"));
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.roleId").exists());
    }

    @Test
    void preventsDuplicateGrantAndRecordsRevocationWithoutDeletingHistory() throws Exception {
        when(jdbc.queryForList(contains("where id = ? for update"), eq(Long.class), eq(7L))).thenReturn(List.of(7L));
        when(jdbc.query(contains("where r.id = ? and r.enabled"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> List.of(roleTargetRow(invocation.getArgument(1), "QUERY USER", 3L)));
        when(jdbc.queryForObject(contains("from \"grant\" where user_id = ? and role_id"),
                eq(Boolean.class), eq(7L), eq(31L))).thenReturn(true);
        mvc.perform(post("/api/admin/grants").with(user("root").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"roleId\":31}"))
                .andExpect(status().isConflict());
        verify(jdbc, never()).queryForObject(contains("insert into \"grant\""), eq(Long.class), any(Object[].class));

        when(jdbc.query(contains("where g.id = ? for update"), any(RowMapper.class), eq(12L)))
                .thenAnswer(invocation -> List.of(grantRow(invocation.getArgument(1), 12L, 7L, "alice1", 31L, "Sales Viewer", "QUERY USER", 3L)));
        when(jdbc.query(contains("where g.id = ?\n"), any(RowMapper.class), eq(12L)))
                .thenAnswer(invocation -> List.of(grantRow(invocation.getArgument(1), 12L, 7L, "alice1", 31L, "Sales Viewer", "QUERY USER", 3L, true)));
        when(jdbc.queryForObject(contains("where g.id = ?"), any(RowMapper.class), eq(12L)))
                .thenAnswer(invocation -> grantRow(invocation.getArgument(1), 12L, 7L, "alice1", 31L, "Sales Viewer", "QUERY USER", 3L, true));
        mvc.perform(delete("/api/admin/grants/12").with(user("root").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revokedAt").isNotEmpty());
        var ordered = inOrder(jdbc);
        ordered.verify(jdbc).update(contains("set revoked_by ="), eq("root"), eq(12L));
        verify(jdbc).update(contains("set revoked_by ="), eq("root"), eq(12L));
        verify(jdbc).update("update profile set security_version = security_version + 1 where user_id = (select user_id from profile where id = ?)", 7L);
        verify(jdbc, never()).update(startsWith("delete from \"grant\""), any(Object[].class));
    }

    @Test
    void maintainersCanAssignOnlyTeamRolesWithinTheirScope() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), eq(3L))).thenReturn(true);
        when(jdbc.query(contains("team_id = ? and lower(username) = lower(?)"), any(RowMapper.class), eq(3L), eq("alice1"))).thenReturn(List.of());
        when(jdbc.query(startsWith("insert into \"user\""), any(RowMapper.class), eq("alice1"), anyString())).thenReturn(List.of(77L));
        when(jdbc.query(contains("on conflict (team_id, username)"), any(RowMapper.class), eq("alice1"), eq(77L), eq(3L), eq("boss")))
                .thenReturn(List.of(7L));
        when(jdbc.queryForList(contains("where id = ? for update"), eq(Long.class), eq(7L))).thenReturn(List.of(7L));
        when(jdbc.query(contains("where r.id = ? and r.enabled"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> List.of(roleTargetRow(invocation.getArgument(1), "QUERY USER", 3L)));
        when(jdbc.queryForObject(contains("from \"grant\" where user_id = ? and role_id"),
                eq(Boolean.class), eq(7L), eq(31L))).thenReturn(false);
        when(jdbc.queryForObject(contains("insert into \"grant\""), eq(Long.class), eq(7L), eq(31L), eq("boss"))).thenReturn(11L);
        when(jdbc.queryForObject(contains("where g.id = ?"), any(RowMapper.class), eq(11L)))
                .thenAnswer(invocation -> grantRow(invocation.getArgument(1), 11L, 7L, "alice1", 31L,
                        "Sales Viewer", "QUERY USER", 3L));
        mvc.perform(post("/api/admin/grants").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"alice1\",\"roleId\":31}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.teamId").value(3));

        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), eq(4L))).thenReturn(false);
        when(jdbc.query(contains("where r.id = ? and r.enabled"), any(RowMapper.class), eq(32L)))
                .thenAnswer(invocation -> List.of(roleTargetRow(invocation.getArgument(1), "QUERY USER", 4L)));
        mvc.perform(post("/api/admin/grants").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"alice1\",\"roleId\":32}"))
                .andExpect(status().isForbidden());
        when(jdbc.query(contains("where r.id = ? and r.enabled"), any(RowMapper.class), eq(33L)))
                .thenAnswer(invocation -> List.of(roleTargetRow(invocation.getArgument(1), "ADMIN", null)));
        mvc.perform(post("/api/admin/grants").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"alice1\",\"roleId\":33}"))
                .andExpect(status().isForbidden());
        verify(jdbc, times(1)).queryForObject(contains("insert into \"grant\""), eq(Long.class), eq(7L), eq(31L), eq("boss"));
    }

    @Test
    void maintainersCanGrantASelectedTeamUserById() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), eq(3L))).thenReturn(true);
        when(jdbc.queryForList(contains("where id = ? for update"), eq(Long.class), eq(7L))).thenReturn(List.of(7L));
        when(jdbc.query(contains("where r.id = ? and r.enabled"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> List.of(roleTargetRow(invocation.getArgument(1), "QUERY USER", 3L)));
        when(jdbc.queryForObject(contains("select team_id from profile"), eq(Long.class), eq(7L))).thenReturn(3L);
        when(jdbc.queryForObject(contains("from \"grant\" where user_id = ? and role_id"),
                eq(Boolean.class), eq(7L), eq(31L))).thenReturn(false);
        when(jdbc.queryForObject(contains("insert into \"grant\""), eq(Long.class), eq(7L), eq(31L), eq("boss"))).thenReturn(11L);
        when(jdbc.queryForObject(contains("from \"grant\" g join role r"), any(RowMapper.class), eq(11L)))
                .thenAnswer(invocation -> grantRow(invocation.getArgument(1), 11L, 7L, "alice1", 31L,
                        "Sales Viewer", "QUERY USER", 3L));

        mvc.perform(post("/api/admin/grants").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":7,\"roleId\":31}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("alice1"));
        verify(jdbc).queryForObject(contains("insert into \"grant\""), eq(Long.class), eq(7L), eq(31L), eq("boss"));
    }

    @Test
    void maintainersCanCreateAndDisableOnlyRolesInTheirActiveTeam() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), eq(3L))).thenReturn(true);
        when(jdbc.queryForObject(contains("from team where id = ? and enabled"), eq(Boolean.class), eq(3L))).thenReturn(true);
        when(jdbc.queryForObject(contains("insert into role"), eq(Long.class), eq("Sales Viewer"), eq(3L),
                eq("QUERY USER"), eq("boss"))).thenReturn(31L);
        when(jdbc.queryForObject(contains("from role r left join team t on"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> roleOptionRow(invocation.getArgument(1), 31L, "QUERY USER", 3L, "Sales Viewer", true));
        mvc.perform(post("/api/admin/grants/roles").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Sales Viewer\",\"role\":\"QUERY USER\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.teamId").value(3))
                .andExpect(jsonPath("$.role").value("QUERY USER"));

        when(jdbc.query(contains("from role r left join team t on"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> List.of(lockedRoleRow(invocation.getArgument(1), "QUERY USER", 3L, "Sales Viewer", true)));
        when(jdbc.queryForObject(contains("from role r left join team t on"), any(RowMapper.class), eq(31L)))
                .thenAnswer(invocation -> roleOptionRow(invocation.getArgument(1), 31L, "QUERY USER", 3L, "Sales Viewer", false));
        mvc.perform(put("/api/admin/grants/roles/31").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Sales Viewer\",\"enabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        verify(jdbc).update(contains("update role set name = ?, enabled = ?"), eq("Sales Viewer"), eq(false), eq("boss"), eq(31L));

        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), eq(4L))).thenReturn(false);
        mvc.perform(post("/api/admin/grants/roles").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Other Viewer\",\"role\":\"QUERY USER\",\"teamId\":4}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/grants/roles").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Extra Maintainer\",\"role\":\"TEAM MAINTAINER\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Maintainers can create only QUERY USER roles"));
        verify(jdbc, never()).queryForObject(contains("insert into role"), eq(Long.class), eq("Other Viewer"), eq(3L),
                eq("QUERY USER"), eq("boss"));
        verify(jdbc, never()).queryForObject(contains("insert into role"), eq(Long.class), eq("Extra Maintainer"), eq(3L),
                eq("TEAM MAINTAINER"), eq("boss"));
    }

    @Test
    void maintainersCannotRevokeRolesOutsideTheirTeams() throws Exception {
        when(jdbc.queryForObject(contains("r.role_type = 'ADMIN'"), eq(Boolean.class), eq("boss"))).thenReturn(false);
        when(jdbc.queryForObject(contains("r.role_type = 'TEAM MAINTAINER'"), eq(Boolean.class), eq("boss"))).thenReturn(true);
        when(jdbc.query(contains("where g.id = ? for update"), any(RowMapper.class), eq(12L)))
                .thenAnswer(invocation -> List.of(grantRow(invocation.getArgument(1), 12L, 7L, "alice1", 31L,
                        "Other Viewer", "QUERY USER", 4L)));
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("boss"), eq(4L))).thenReturn(false);
        mvc.perform(delete("/api/admin/grants/12").with(user("boss").roles("MAINTAINER")).header("X-Active-Team", "3").with(csrf()))
                .andExpect(status().isForbidden());
        verify(jdbc, never()).update(contains("set revoked_at"), any(Object[].class));
    }

    private Object roleTargetRow(RowMapper mapper, String role, Long teamId) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("role_type")).thenReturn(role);
        when(rs.getObject("team_id", Long.class)).thenReturn(teamId);
        return mapper.mapRow(rs, 0);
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

    private Object roleOptionRow(RowMapper mapper, long id, String role, Long teamId, String name, boolean enabled) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(id);
        when(rs.getString("name")).thenReturn(name);
        when(rs.getString("role_type")).thenReturn(role);
        when(rs.getObject("team_id", Long.class)).thenReturn(teamId);
        when(rs.getString("team_name")).thenReturn(teamId == null ? null : "Sales Team");
        when(rs.getBoolean("enabled")).thenReturn(enabled);
        return mapper.mapRow(rs, 0);
    }

    private Object lockedRoleRow(RowMapper mapper, String role, Long teamId, String name, boolean enabled) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("role_type")).thenReturn(role);
        when(rs.getObject("team_id", Long.class)).thenReturn(teamId);
        when(rs.getString("name")).thenReturn(name);
        when(rs.getBoolean("enabled")).thenReturn(enabled);
        return mapper.mapRow(rs, 0);
    }

    private Object grantRow(RowMapper mapper, long id, long userId, String username, long roleId, String roleName,
                            String role, Long teamId) throws Exception {
        return grantRow(mapper, id, userId, username, roleId, roleName, role, teamId, false);
    }

    private Object grantRow(RowMapper mapper, long id, long userId, String username, long roleId, String roleName,
                            String role, Long teamId, boolean revoked) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(id);
        when(rs.getLong("user_id")).thenReturn(userId);
        when(rs.getString("username")).thenReturn(username);
        when(rs.getLong("role_id")).thenReturn(roleId);
        when(rs.getString("role_name")).thenReturn(roleName);
        when(rs.getString("role_type")).thenReturn(role);
        when(rs.getObject("team_id", Long.class)).thenReturn(teamId);
        when(rs.getString("team_name")).thenReturn(teamId == null ? null : "Sales Team");
        when(rs.getLong("granted_by")).thenReturn(1L);
        when(rs.getObject("granted_at", LocalDateTime.class)).thenReturn(LocalDateTime.parse("2026-12-01T10:00:00"));
        when(rs.getObject("revoked_by", Long.class)).thenReturn(revoked ? 1L : null);
        when(rs.getObject("revoked_at", LocalDateTime.class)).thenReturn(revoked ? LocalDateTime.parse("2026-12-02T10:00:00") : null);
        return mapper.mapRow(rs, 0);
    }
}

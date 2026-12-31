package app.twentytwenty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.security.Principal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.jdbc.core.JdbcTemplate;

class QueryControllerTests {
    @Test
    void queryUsersSeeAccessibleQueriesAcrossTeamsEvenWhenTheyAreAlsoMaintainers() {
        var catalog = mock(CatalogRepository.class);
        var controller = new QueryController(catalog, mock(QueryService.class), mock(ExportService.class),
                mock(EmailService.class), mock(JdbcTemplate.class));
        Principal principal = () -> "analyst";
        var authentication = new UsernamePasswordAuthenticationToken("analyst", "unused", List.of(
                new SimpleGrantedAuthority("ROLE_MAINTAINER"), new SimpleGrantedAuthority("ROLE_QUERY USER")));
        when(catalog.groups("analyst")).thenReturn(List.of());

        assertEquals(List.of(), controller.list(principal, authentication));

        verify(catalog).groups("analyst");
        verify(catalog, never()).groups("analyst", 3L);
    }
}

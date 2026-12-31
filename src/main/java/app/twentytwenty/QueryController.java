package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.io.IOException;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/queries")
public class QueryController {
    private final CatalogRepository catalog;
    private final QueryService queries;
    private final ExportService exports;
    private final EmailService emails;
    private final AdministrationAccess access;

    public QueryController(CatalogRepository catalog, QueryService queries, ExportService exports, EmailService emails, JdbcTemplate jdbc) {
        this.catalog = catalog;
        this.queries = queries;
        this.exports = exports;
        this.emails = emails;
        this.access = new AdministrationAccess(jdbc);
    }

    @GetMapping
    public List<DatabaseGroup> list(Principal user, Authentication authentication) {
        Long teamId = selectedTeam(user, authentication);
        return teamId == null ? catalog.groups(user.getName()) : catalog.groups(user.getName(), teamId);
    }

    @PostMapping("/{id}/preview")
    public Result preview(Principal user, Authentication authentication, @PathVariable long id, @RequestBody RunRequest request) {
        var query = authorize(user, authentication, id, Action.PREVIEW);
        return queries.execute(query, Action.PREVIEW, request.parameters());
    }

    @PostMapping("/{id}/csv")
    public ResponseEntity<byte[]> csv(Principal user, Authentication authentication, @PathVariable long id, @RequestBody RunRequest request) {
        var query = authorize(user, authentication, id, Action.CSV);
        var result = queries.execute(query, Action.CSV, request.parameters());
        return download(id, "csv", "text/csv;charset=UTF-8", exports.csv(result), result);
    }

    @PostMapping("/{id}/xlsx")
    public ResponseEntity<byte[]> xlsx(Principal user, Authentication authentication, @PathVariable long id, @RequestBody RunRequest request) throws IOException {
        var query = authorize(user, authentication, id, Action.XLSX);
        var result = queries.execute(query, Action.XLSX, request.parameters());
        return download(id, "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", exports.xlsx(result), result);
    }

    @PostMapping("/{id}/email")
    public Map<String, Object> email(Principal user, Authentication authentication, @PathVariable long id, @RequestBody RunRequest request)
            throws IOException {
        var query = authorize(user, authentication, id, Action.EMAIL);
        var result = queries.execute(query, Action.EMAIL, request.parameters());
        long emailId = emails.queue(query, result);
        return Map.of("message", "Email queued for delivery to the configured recipients",
                "emailId", emailId, "truncated", result.truncated());
    }

    private ResponseEntity<byte[]> download(long id, String extension, String type, byte[] content, Result result) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(type))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("query-" + id + "." + extension).build().toString())
                .header("X-Result-Truncated", Boolean.toString(result.truncated()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store").body(content);
    }

    private Long selectedTeam(Principal principal, Authentication authentication) {
        if (authentication.getAuthorities().stream().anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"))) return null;
        if (authentication.getAuthorities().stream().anyMatch(authority -> authority.getAuthority().equals("ROLE_QUERY USER"))) return null;
        if (authentication.getAuthorities().stream().anyMatch(authority -> authority.getAuthority().equals("ROLE_MAINTAINER")))
            return access.activeTeamId(principal, false);
        return null;
    }

    private SavedQuery authorize(Principal principal, Authentication authentication, long id, Action action) {
        Long teamId = selectedTeam(principal, authentication);
        return teamId == null ? queries.authorize(principal.getName(), id, action)
                : queries.authorize(principal.getName(), id, action, teamId);
    }
}
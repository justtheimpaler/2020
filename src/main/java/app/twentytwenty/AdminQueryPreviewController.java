package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.security.Principal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/queries/preview")
public class AdminQueryPreviewController {
    private final JdbcTemplate jdbc;
    private final AdministrationAccess access;
    private final QueryService queries;

    public record PreviewRequest(AdminController.NewQuery definition, Map<String, String> parameters) {}

    public AdminQueryPreviewController(JdbcTemplate jdbc, QueryService queries) {
        this.jdbc = jdbc;
        this.access = new AdministrationAccess(jdbc);
        this.queries = queries;
    }

    @PostMapping("/validate")
    public List<Parameter> validate(Principal principal, @RequestBody AdminController.NewQuery definition) {
        return draft(principal, definition).parameters();
    }

    @PostMapping
    public ResponseEntity<?> preview(Principal principal, @RequestBody PreviewRequest request) {
        var query = draft(principal, request.definition());
        try {
            return ResponseEntity.ok(queries.execute(query, Action.PREVIEW, request.parameters()));
        } catch (DataAccessException | TransactionException exception) {
            // SQL diagnostics are returned only to trusted authors, never through the public report API.
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of(
                    "executionError", true, "message", executionMessage(exception)));
        }
    }

    private SavedQuery draft(Principal principal, AdminController.NewQuery definition) {
        boolean admin = access.requireManagement(principal);
        AdminController.validatePreview(definition);
        access.requireDatabase(principal, admin, definition.databaseId());
        var codes = jdbc.queryForList("select config_code from query_database where id = ? and enabled",
                String.class, definition.databaseId());
        if (codes.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select an enabled database");
        var parameters = new ArrayList<Parameter>();
        var definitions = definition.parameters() == null ? List.<AdminController.NewParameter>of() : definition.parameters();
        for (var parameter : definitions) {
            var minimum = parameter.type() == ParameterType.YEAR && parameter.minimum() == null
                    ? DEFAULT_YEAR_MINIMUM : parameter.minimum();
            var maximum = parameter.type() == ParameterType.YEAR && parameter.maximum() == null
                    ? DEFAULT_YEAR_MAXIMUM : parameter.maximum();
            parameters.add(new Parameter(parameters.size() + 1, parameter.name(), parameter.label(), parameter.type(),
                    parameter.required(), parameter.pattern() == null || parameter.pattern().isBlank() ? null : parameter.pattern(),
                    parameter.maxLength(), minimum, maximum, parameter.optionValues()));
        }
        return new SavedQuery(0, definition.databaseId(), "", codes.getFirst(), definition.title(), definition.description(),
                definition.sql(), definition.actions(), definition.scheduled(), null,
                definition.previewLimit() == null ? 1000 : definition.previewLimit(), null, null, List.copyOf(parameters));
    }

    private static String executionMessage(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null
                    && !sql.getSQLState().startsWith("08") && !sql.getSQLState().startsWith("28")
                    && sql.getMessage() != null && !sql.getMessage().isBlank()) {
                return sql.getMessage();
            }
        }
        return "The query could not execute or timed out. Check the SQL and database connection.";
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> administrationError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message",
                exception.getReason() == null ? "Unable to preview the query" : exception.getReason()));
    }
}

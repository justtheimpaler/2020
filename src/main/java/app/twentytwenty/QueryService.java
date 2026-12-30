package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class QueryService {
    private static final Logger log = LoggerFactory.getLogger(QueryService.class);
    private final CatalogRepository catalog;
    private final ParameterValidator validator;
    private final SecondaryDatabases databases;
    private final AppProperties properties;
    private final QueryExecutionLog executions;

    public QueryService(CatalogRepository catalog, ParameterValidator validator,
                        SecondaryDatabases databases, AppProperties properties, QueryExecutionLog executions) {
        this.catalog = catalog;
        this.validator = validator;
        this.databases = databases;
        this.properties = properties;
        this.executions = executions;
    }

    public SavedQuery authorize(String username, long id, Action action) {
        return authorize(username, id, action, null);
    }

    public SavedQuery authorize(String username, long id, Action action, Long teamId) {
        var query = teamId == null ? catalog.authorized(username, id) : catalog.authorized(username, id, teamId);
        if (!query.permits(action)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This action is disabled for the query");
        }
        return query;
    }

    public Result execute(SavedQuery query, Action action, Map<String, String> parameters) {
        return execute(query, action, parameters, QueryExecutionLog.ExecutionType.INTERACTIVE);
    }

    public Result executeScheduled(SavedQuery query) {
        return execute(query, Action.EMAIL, Map.of(), QueryExecutionLog.ExecutionType.SCHEDULED);
    }

    private Result execute(SavedQuery query, Action action, Map<String, String> parameters,
                           QueryExecutionLog.ExecutionType type) {
        long executionId = executions.start(query, action, type);
        Result result;
        try {
            result = executeQuery(query, action, parameters);
        } catch (RuntimeException exception) {
            log.warn("Query {} failed to run: {}", query.id(), exception.getMessage());
            executions.failed(executionId, exception);
            throw exception;
        }
        executions.successful(executionId);
        return result;
    }

    private Result executeQuery(SavedQuery query, Action action, Map<String, String> parameters) {
        var bindings = validator.validate(query.parameters(), parameters);
        if (!query.sql().stripLeading().matches("(?is)^(SELECT|WITH)\\b.*")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only read-only SELECT queries are supported");
        }
        var parameterDetails = bindings.getValues().entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue() + " (java type: "
                        + (entry.getValue() == null ? "null" : entry.getValue().getClass().getTypeName()) + ")")
                .toList();
        log.info("Executing query {}: {} with parameters {}", query.id(), query.sql(), parameterDetails);
        int limit = action == Action.PREVIEW ? Math.min(query.previewLimit(), properties.maxRows())
                : properties.maxRows();
        var source = databases.get(query.databaseId());
        var manager = new DataSourceTransactionManager(source) {
            @Override
            protected void prepareTransactionalConnection(Connection connection, TransactionDefinition definition) throws SQLException {
                if (postgres(connection)) super.prepareTransactionalConnection(connection, definition);
            }
        };
        manager.setEnforceReadOnly(true);
        var transaction = new TransactionTemplate(manager);
        transaction.setReadOnly(true);
        transaction.setTimeout(properties.timeoutSeconds());
        return transaction.execute(status -> {
            var jdbc = new JdbcTemplate(source);
            jdbc.setQueryTimeout(properties.timeoutSeconds());
            jdbc.setMaxRows(limit + 1);
            jdbc.setFetchSize(Math.min(200, limit + 1));
            // Transaction-local PostgreSQL timeout also bounds server execution.
            jdbc.execute((ConnectionCallback<Void>) connection -> {
                if (postgres(connection)) {
                    try (var statement = connection.prepareStatement("select set_config('statement_timeout', ?, true)")) {
                        statement.setString(1, properties.timeoutSeconds() + "s");
                        statement.execute();
                    }
                }
                return null;
            });
            return new NamedParameterJdbcTemplate(jdbc).query(query.sql(), bindings,
                    (ResultSetExtractor<Result>) rs -> collect(rs, limit));
        });
    }

    private boolean postgres(Connection connection) throws SQLException {
        return "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName());
    }

    private Result collect(ResultSet rs, int limit) throws SQLException {
        var columns = new ArrayList<String>();
        var metadata = rs.getMetaData();
        for (int column = 1; column <= metadata.getColumnCount(); column++) {
            columns.add(metadata.getColumnLabel(column));
        }
        List<List<Object>> rows = new ArrayList<>();
        boolean truncated = false;
        while (rs.next()) {
            if (rows.size() == limit) { truncated = true; break; }
            var row = new ArrayList<Object>();
            for (int column = 1; column <= columns.size(); column++) {
                Object value = rs.getObject(column);
                if (value != null && !(value instanceof Number) && !(value instanceof Boolean)) {
                    value = value.toString();
                }
                row.add(value);
            }
            rows.add(Collections.unmodifiableList(row)); // List.copyOf rejects SQL NULLs.
        }
        return new Result(List.copyOf(columns), List.copyOf(rows), truncated);
    }
}
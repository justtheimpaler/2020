package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class QueryExecutionLog {
    public enum ExecutionType { INTERACTIVE, SCHEDULED }

    private static final Logger log = LoggerFactory.getLogger(QueryExecutionLog.class);
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public QueryExecutionLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        transaction = new TransactionTemplate(new DataSourceTransactionManager(Objects.requireNonNull(jdbc.getDataSource())));
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setTimeout(5);
    }

    public long start(SavedQuery query, Action action, ExecutionType type) {
        String username;
        if (type == ExecutionType.SCHEDULED) {
            username = null; // Background jobs are not initiated by an application user.
        } else {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated()
                    || authentication instanceof AnonymousAuthenticationToken) {
                throw new IllegalStateException("An authenticated user is required to log an interactive execution");
            }
            username = authentication.getName();
        }
        // Commit before validation or opening the secondary database connection.
        Long id = transaction.execute(status -> {
            Long userId = username == null ? null : Objects.requireNonNull(jdbc.queryForObject(
                    "select id from twenty_twenty.app_user where username = ?", Long.class, username),
                    "Authenticated user did not return an ID");
            return jdbc.queryForObject("""
                    insert into twenty_twenty.query_execution_log
                        (query_id, query_title, database_id, action, user_id, execution_type)
                    values (?, ?, ?, ?, ?, ?) returning id
                    """, Long.class, query.id() > 0 ? query.id() : null, query.title(), query.databaseId(),
                    action.name(), userId, type.name());
        });
        if (id == null) throw new IllegalStateException("Execution log did not return an ID");
        return id;
    }

    public void successful(long id) { finish(id, "SUCCESSFUL", null); }

    public void failed(long id, RuntimeException exception) {
        // Do not store SQL diagnostics, submitted parameters, credentials, or result values.
        finish(id, "FAILED", exception.getClass().getName());
    }

    private void finish(long id, String outcome, String errorType) {
        try {
            transaction.executeWithoutResult(status -> {
                int updated = jdbc.update("""
                        update twenty_twenty.query_execution_log
                        set status = ?, ended_at = greatest(clock_timestamp(), started_at), error_type = ?
                        where id = ? and status = 'IN_PROGRESS'
                        """, outcome, errorType, id);
                if (updated != 1) throw new IllegalStateException("Execution log is missing or already completed");
            });
        } catch (RuntimeException exception) {
            // The committed start survives. Do not retry a successful query or mask its original failure.
            log.error("Could not finalize query execution {} ({})", id, exception.getClass().getSimpleName());
        }
    }
}
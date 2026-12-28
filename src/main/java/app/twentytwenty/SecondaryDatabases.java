package app.twentytwenty;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import javax.sql.DataSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class SecondaryDatabases {
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(SecondaryDatabases.class);
    private final JdbcTemplate jdbc;
    private final JdbcDrivers drivers;
    private final AppProperties properties;
    private final Map<Long, Pool> pools = new HashMap<>();

    record Definition(long databaseId, String url, String username, String password, String driverLocation, String driverClass) {
        @Override public String toString() { return "Database[" + databaseId + "]"; }
    }
    private record Pool(Definition definition, HikariDataSource source) {}

    static final class ConnectionFailure extends RuntimeException {
        private final String databaseMessage;

        ConnectionFailure(String databaseMessage) {
            super("Database connection check failed");
            this.databaseMessage = databaseMessage;
        }

        String databaseMessage() { return databaseMessage; }
    }

    public SecondaryDatabases(JdbcTemplate jdbc, JdbcDrivers drivers, AppProperties properties) {
        this.jdbc = jdbc;
        this.drivers = drivers;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void discover() {
        for (Long databaseId : jdbc.queryForList("""
                select d.id from \"database\" d join jdbc_driver j on j.id = d.jdbc_driver_id
                where d.enabled and j.enabled order by d.id
                """, Long.class)) {
            try { get(databaseId); }
            catch (RuntimeException exception) {
                LoggerFactory.getLogger(getClass()).warn("Could not initialize an active secondary database driver");
            }
        }
    }

    public synchronized DataSource get(long databaseId) {
        pool(active(databaseId));
        // Never hand out an unguarded cached pool. Even a previously obtained DataSource
        // must recheck the catalog, including scheduled jobs and unsaved author previews.
        return new AbstractDataSource() {
            @Override public Connection getConnection() throws SQLException { return open(databaseId); }
            @Override public Connection getConnection(String username, String password) throws SQLException {
                throw new SQLException("Use the configured database credentials");
            }
        };
    }

    private synchronized Connection open(long databaseId) throws SQLException {
        try {
            return pool(active(databaseId)).getConnection();
        } catch (SQLException exception) {
            log.error("Failed to connect to database {}", databaseId, exception);
            throw exception;
        }
    }

    private Definition active(long databaseId) {
        var matches = jdbc.query("""
                select d.id, d.url, d.username, d.password, j.driver_location, j.driver_class
                from "database" d join jdbc_driver j on j.id = d.jdbc_driver_id
                where d.id = ? and d.enabled and j.enabled
                """, (rs, row) -> new Definition(rs.getLong("id"), rs.getString("url"),
                rs.getString("username"), rs.getString("password"), rs.getString("driver_location"), rs.getString("driver_class")), databaseId);
        if (matches.isEmpty()) {
            invalidate(databaseId);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Database is disabled or not configured");
        }
        return matches.getFirst();
    }

    void prepare(Definition definition) {
        drivers.resolve(definition.driverLocation(), definition.driverClass(), definition.url());
    }

    void checkConnection(Definition definition) {
        var source = createPool(definition);
        try {
            try (var connection = source.getConnection()) {
                // Opening the connection validates reachability and credentials before activation.
            }
        } catch (SQLException exception) {
            log.error("Database connection check failed for {}", definition.databaseId(), exception);
            throw new ConnectionFailure(safeConnectionMessage(definition, databaseErrorMessage(exception)));
        } finally {
            source.close();
        }
    }

    private String safeConnectionMessage(Definition definition, String message) {
        if (message == null || message.isBlank()) return "The JDBC driver did not provide an error message.";
        var safe = message.replace(definition.url(), "[database URL]");
        if (definition.password() != null && !definition.password().isEmpty())
            safe = safe.replace(definition.password(), "[redacted]");
        return safe;
    }

    private String databaseErrorMessage(SQLException exception) {
        record Pending(Throwable failure, int depth) {}
        var pending = new ArrayDeque<Pending>();
        var visited = new IdentityHashMap<Throwable, Integer>();
        pending.add(new Pending(exception, 0));
        String message = null;
        int messageDepth = -1;
        while (!pending.isEmpty()) {
            var current = pending.removeFirst();
            var previousDepth = visited.get(current.failure());
            if (previousDepth != null && previousDepth >= current.depth()) continue;
            visited.put(current.failure(), current.depth());
            if (current.failure() instanceof SQLException sqlException) {
                if (sqlException.getMessage() != null && !sqlException.getMessage().isBlank()
                        && current.depth() >= messageDepth) {
                    message = sqlException.getMessage();
                    messageDepth = current.depth();
                }
                if (sqlException.getNextException() != null)
                    pending.addLast(new Pending(sqlException.getNextException(), current.depth() + 1));
            }
            if (current.failure().getCause() != null)
                pending.addLast(new Pending(current.failure().getCause(), current.depth() + 1));
        }
        return message == null ? "The JDBC driver did not provide an error message." : message;
    }

    private HikariDataSource pool(Definition definition) {
        var existing = pools.get(definition.databaseId());
        if (existing != null && existing.definition().equals(definition)) return existing.source();
        invalidate(definition.databaseId());
        var source = createPool(definition);
        pools.put(definition.databaseId(), new Pool(definition, source));
        return source;
    }

    private HikariDataSource createPool(Definition definition) {
        var driver = drivers.resolve(definition.driverLocation(), definition.driverClass(), definition.url());
        var config = new HikariConfig();
        // Pass the Driver directly: DriverManager cannot see services in isolated JAR loaders.
        config.setDataSource(new AbstractDataSource() {
            @Override public Connection getConnection() throws SQLException {
                return connect(definition, driver);
            }
            @Override public Connection getConnection(String username, String password) throws SQLException {
                return getConnection();
            }
        });
        config.setPoolName("query-" + definition.databaseId());
        config.setMaximumPoolSize(4);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(5000);
        config.setInitializationFailTimeout(-1);
        config.setReadOnly(true);
        return new HikariDataSource(config);
    }

    private Connection connect(Definition definition, java.sql.Driver driver) throws SQLException {
        var credentials = new Properties();
        credentials.setProperty("user", definition.username());
        credentials.setProperty("password", definition.password());
        if (definition.url().startsWith("jdbc:postgresql:")) {
            credentials.setProperty("connectTimeout", "5");
            credentials.setProperty("socketTimeout", Integer.toString(properties.timeoutSeconds() + 5));
        }
        var connection = driver.connect(definition.url(), credentials);
        if (connection == null) throw new SQLException("Driver does not support the configured database");
        return connection;
    }

    public synchronized void invalidate(long databaseId) {
        var pool = pools.remove(databaseId);
        if (pool != null) pool.source().close();
    }

    @PreDestroy
    public synchronized void close() {
        pools.values().forEach(pool -> pool.source().close());
        pools.clear();
    }
}
package app.twentytwenty;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class EmailQueue {
    private final HikariDataSource source;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    @Autowired
    public EmailQueue(@Value("${app.email-database.url}") String url,
                      @Value("${app.email-database.username}") String username,
                      @Value("${app.email-database.password}") String password,
                      @Value("${app.timeout-seconds:30}") int timeoutSeconds) {
        var config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(username);
        config.setPassword(password);
        config.setPoolName("email-queue");
        config.setMaximumPoolSize(2);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(5000);
        config.setInitializationFailTimeout(-1);
        config.addDataSourceProperty("connectTimeout", "5");
        config.addDataSourceProperty("socketTimeout", Integer.toString(timeoutSeconds + 5));
        source = new HikariDataSource(config);
        jdbc = new JdbcTemplate(source);
        jdbc.setQueryTimeout(timeoutSeconds);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
        transaction.setTimeout(timeoutSeconds);
    }

    EmailQueue(JdbcTemplate jdbc, TransactionTemplate transaction) {
        source = null;
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    public long enqueue(String from, String recipients, String subject, String body,
                        String attachmentName, byte[] attachment) {
        return enqueue(from, recipients, "", subject, body, attachmentName, attachment);
    }

    public long enqueue(String from, String recipients, String cc, String subject, String body,
                        String attachmentName, byte[] attachment) {
        return transaction.execute(status -> {
            Long id = jdbc.queryForObject("""
                    insert into public.email(from_email, subject, to_list, cc_list, body, status)
                    values (?, ?, ?, ?, ?, 'SUBMITTED') returning id
                    """, Long.class, from, subject, recipients, cc, body);
            if (id == null) throw new IllegalStateException("Email queue did not return an ID");
            jdbc.update("""
                    insert into public.attachment(email_id, name, content) values (?, ?, ?)
                    """, id, attachmentName, attachment);
            return id;
        });
    }

    @PreDestroy
    public void close() { if (source != null) source.close(); }
}
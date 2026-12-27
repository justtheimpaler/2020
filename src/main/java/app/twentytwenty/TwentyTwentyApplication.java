package app.twentytwenty;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class TwentyTwentyApplication {
    private static final Logger log = LoggerFactory.getLogger(TwentyTwentyApplication.class);

    public static void main(String[] args) {
        var context = SpringApplication.run(TwentyTwentyApplication.class, args);
        var environment = context.getEnvironment();
        log.info("Started {} version {}", environment.getProperty("spring.application.name", "application"),
                environment.getProperty("app.version", "unknown"));
    }
}
package app.twentytwenty;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(int maxRows, int timeoutSeconds, String bootstrapUsername, String bootstrapPassword) {}
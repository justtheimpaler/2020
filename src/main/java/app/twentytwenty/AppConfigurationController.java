package app.twentytwenty;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/config")
public class AppConfigurationController {
    private final JdbcTemplate jdbc;
    private final String version;

    public AppConfigurationController(JdbcTemplate jdbc, @Value("${app.version}") String version) {
        this.jdbc = jdbc;
        this.version = version;
    }

    @GetMapping("/badge")
    public Map<String, String> badge() {
        List<String> values = jdbc.queryForList("select value from property where name = ?", String.class, "APP_BADGE");
        String badge = values.isEmpty() || values.getFirst() == null ? "" : values.getFirst().trim();
        return Map.of("badge", badge);
    }

    @GetMapping("/version")
    public Map<String, String> version() { return Map.of("version", version); }
}
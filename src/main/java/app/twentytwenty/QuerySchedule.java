package app.twentytwenty;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.quartz.CronExpression;
import org.quartz.impl.calendar.WeeklyCalendar;
import tools.jackson.databind.json.JsonMapper;

/** Calendar fields are intersected. Weekdays use ISO numbering (Monday=1, Sunday=7). */
public record QuerySchedule(Field dayOfMonth, Field hour, Field minute, Field weekday, Field month) {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    public enum Mode { ALL, VALUES, RANGE, EVERY, LAST_DAY }
    public record Field(Mode mode, List<Integer> values, Integer from, Integer to, Integer every, Boolean lastDay) {
        public Field(Mode mode, List<Integer> values, Integer from, Integer to, Integer every) {
            this(mode, values, from, to, every, null);
        }

        private boolean valid(int min, int max, boolean periodic, boolean allowLastDay) {
            if (mode == null || (Boolean.TRUE.equals(lastDay) && !allowLastDay)) return false;
            return switch (mode) {
                case ALL -> true;
                case VALUES -> values != null && (!values.isEmpty() || Boolean.TRUE.equals(lastDay)) && values.size() <= max - min + 1
                        && values.stream().allMatch(value -> value != null && value >= min && value <= max)
                        && values.stream().distinct().count() == values.size();
                case RANGE -> from != null && to != null && from >= min && to <= max && from <= to;
                case EVERY -> periodic && every != null && every >= 1 && every <= max - min + 1;
                case LAST_DAY -> allowLastDay;
            };
        }

        private String cron(int units) {
            return switch (mode) {
                case ALL -> "*";
                case VALUES -> {
                    var selected = values.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
                    yield Boolean.TRUE.equals(lastDay) ? (selected.isEmpty() ? "L" : selected + ",L") : selected;
                }
                case RANGE -> from.equals(to) ? from.toString() : from + "-" + to;
                case EVERY -> every == units ? "0" : "0/" + every;
                case LAST_DAY -> "L";
            };
        }

        private boolean includes(int value) {
            return switch (mode) {
                case ALL -> true;
                case VALUES -> values.contains(value);
                case RANGE -> value >= from && value <= to;
                case EVERY -> value % every == 0;
                case LAST_DAY -> throw new IllegalStateException("Last day is only supported for day-of-month cron");
            };
        }
    }

    public Map<String, String> errors() {
        var errors = new LinkedHashMap<String, String>();
        check(errors, "dayOfMonth", dayOfMonth, 1, 31, false);
        check(errors, "hour", hour, 0, 23, true);
        check(errors, "minute", minute, 0, 59, true);
        check(errors, "weekday", weekday, 1, 7, false);
        check(errors, "month", month, 1, 12, false);
        if (errors.isEmpty() && !isValidCron(cronExpression()))
            errors.put("schedule", "Schedule must produce a valid Quartz cron expression");
        return errors;
    }

    public static boolean isValidCron(String cron) {
        return cron != null && !cron.isBlank() && cron.length() <= 1000
                && CronExpression.isValidExpression(cron.trim());
    }

    private static void check(Map<String, String> errors, String name, Field field, int min, int max, boolean periodic) {
        if (field == null || !field.valid(min, max, periodic, "dayOfMonth".equals(name)))
            errors.put("schedule." + name, "Choose values or an inclusive range from " + min + " to " + max
                    + (periodic ? ", or an interval from 1 to " + (max - min + 1) : "")
                    + ("dayOfMonth".equals(name) ? ", or the last day of the month" : ""));
    }

    public String cron() {
        if (!errors().isEmpty()) throw new IllegalArgumentException("Invalid schedule options");
        return cronExpression();
    }

    private String cronExpression() {
        // Quartz cannot combine day-of-month and weekday; a WeeklyCalendar supplies the latter.
        return "0 " + minute.cron(60) + " " + hour.cron(24) + " " + dayOfMonth.cron(31) + " " + month.cron(12) + " ?";
    }

    public WeeklyCalendar calendar(TimeZone timeZone) {
        if (!errors().isEmpty()) throw new IllegalArgumentException("Invalid schedule options");
        var calendar = new WeeklyCalendar(timeZone);
        var excluded = new boolean[8];
        IntStream.rangeClosed(1, 7).forEach(iso -> excluded[iso % 7 + 1] = !weekday.includes(iso));
        calendar.setDaysExcluded(excluded);
        return calendar;
    }

    public String toJson() { return JSON.writeValueAsString(this); }

    public static QuerySchedule fromJson(String json) {
        if (json == null) return null;
        try { return JSON.readValue(json, QuerySchedule.class); }
        catch (RuntimeException exception) {
            // Invalid direct database edits must not prevent other reports from loading/running.
            return new QuerySchedule(null, null, null, null, null);
        }
    }
}
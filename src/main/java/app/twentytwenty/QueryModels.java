package app.twentytwenty;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public final class QueryModels {
    private QueryModels() {}

    public static final BigDecimal DEFAULT_YEAR_MINIMUM = BigDecimal.valueOf(1900);
    public static final BigDecimal DEFAULT_YEAR_MAXIMUM = BigDecimal.valueOf(2100);

    public record Color(long id, String rbg, boolean vividColor) {
        public Color(long id, String rbg) { this(id, rbg, false); }
    }

    public enum ParameterType {
        STRING, NUMERIC, DATE, DATETIME, BOOLEAN, DATE_RANGE, DATE_TIME_RANGE,
        YEAR, YEAR_MONTH, YEAR_RANGE, YEAR_MONTH_RANGE, SET_OF_WEEKDAYS, WEEKDAY, MONTH, TIME, TIME_RANGE,
        STRING_SELECT_ONE_RADIO, NUMERIC_SELECT_ONE_RADIO,
        STRING_SELECT_ONE_DROPDOWN, NUMERIC_SELECT_ONE_DROPDOWN,
        STRING_SELECT_MANY, NUMERIC_SELECT_MANY;

        public boolean selectOne() {
            return switch (this) {
                case STRING_SELECT_ONE_RADIO, NUMERIC_SELECT_ONE_RADIO,
                        STRING_SELECT_ONE_DROPDOWN, NUMERIC_SELECT_ONE_DROPDOWN -> true;
                default -> false;
            };
        }

        public boolean numericSelectOne() {
            return this == NUMERIC_SELECT_ONE_RADIO || this == NUMERIC_SELECT_ONE_DROPDOWN;
        }

        public boolean selectMany() {
            return this == STRING_SELECT_MANY || this == NUMERIC_SELECT_MANY;
        }

        public boolean selectChoice() { return selectOne() || selectMany(); }

        public static ParameterType fromDatabase(String value) {
            return switch (value) {
                case "HOUR" -> TIME;
                case "HOUR_RANGE" -> TIME_RANGE;
                default -> valueOf(value);
            };
        }

        public String databaseValue() { return name(); }

        public boolean numericSelectChoice() { return numericSelectOne() || this == NUMERIC_SELECT_MANY; }

        public boolean supportsPattern() {
            return switch (this) {
                case DATE, DATE_RANGE, DATETIME, DATE_TIME_RANGE, TIME, TIME_RANGE, WEEKDAY, MONTH, YEAR, YEAR_MONTH,
                        YEAR_RANGE, YEAR_MONTH_RANGE, SET_OF_WEEKDAYS,
                        STRING_SELECT_ONE_RADIO, NUMERIC_SELECT_ONE_RADIO,
                        STRING_SELECT_ONE_DROPDOWN, NUMERIC_SELECT_ONE_DROPDOWN,
                        STRING_SELECT_MANY, NUMERIC_SELECT_MANY -> false;
                default -> true;
            };
        }

        public boolean supportsMaxLength() {
            return switch (this) {
                case BOOLEAN, DATE, DATE_RANGE, DATETIME, DATE_TIME_RANGE, TIME, TIME_RANGE, WEEKDAY, MONTH, YEAR, YEAR_MONTH,
                        YEAR_RANGE, YEAR_MONTH_RANGE, SET_OF_WEEKDAYS -> false;
                default -> !selectChoice();
            };
        }

        public boolean range() {
            return switch (this) {
                case DATE_RANGE, DATE_TIME_RANGE, YEAR_RANGE, YEAR_MONTH_RANGE, TIME_RANGE -> true;
                default -> false;
            };
        }

        public List<String> bindingNames(String name) {
            if (this == YEAR_MONTH) return List.of(name + "_year", name + "_month");
            if (this == YEAR_MONTH_RANGE) return List.of(name + "_from_year", name + "_from_month",
                    name + "_to_year", name + "_to_month");
            return range() ? List.of(name + "_from", name + "_to") : List.of(name);
        }
    }
    public enum Action { PREVIEW, CSV, XLSX, EMAIL }
    public enum AttachmentType { CSV, XLSX }

    public record Parameter(long id, String name, String label, ParameterType type,
                            boolean required, String pattern, Integer maxLength,
                            BigDecimal minimum, BigDecimal maximum, String optionValues) {
        public Parameter(long id, String name, String label, ParameterType type, boolean required,
                         String pattern, Integer maxLength, BigDecimal minimum, BigDecimal maximum) {
            this(id, name, label, type, required, pattern, maxLength, minimum, maximum, null);
        }
    }
    public record Actions(boolean preview, boolean csv, boolean xlsx, boolean email) {
        // Response metadata derived by the owning query, never configurable permissions.
        public static Actions forSchedule(boolean scheduled) {
            return new Actions(true, true, true, scheduled);
        }
    }
    public record QueryCard(long id, String title, String description, Actions actions,
                            boolean scheduled, String cronSchedule, List<Parameter> parameters, QuerySchedule schedule, String queryColor) {
        public QueryCard { actions = Actions.forSchedule(scheduled); }
        public QueryCard(long id, String title, String description, Actions actions,
                         boolean scheduled, String cronSchedule, List<Parameter> parameters, QuerySchedule schedule) {
            this(id, title, description, actions, scheduled, cronSchedule, parameters, schedule, null);
        }
        public QueryCard(long id, String title, String description, Actions actions,
                         boolean scheduled, String cronSchedule, List<Parameter> parameters) {
            this(id, title, description, actions, scheduled, cronSchedule, parameters, null);
        }
    }
    public record DatabaseGroup(long id, String title, List<QueryCard> queries,
                                String foregroundColor, String backgroundColor, String accentColor) {}
    public record SavedQuery(long id, long databaseId, String databaseTitle,
                             String title, String description, String sql, Actions actions,
                              boolean scheduled, String cronSchedule, int previewLimit, String emailTo, String emailSubject,
                             List<Parameter> parameters, QuerySchedule schedule, AttachmentType attachmentType,
                             String emailCc, String emailBody, String queryColor) {
        public SavedQuery {
            actions = Actions.forSchedule(scheduled);
            attachmentType = attachmentType == null ? AttachmentType.XLSX : attachmentType;
        }
        public SavedQuery(long id, long databaseId, String databaseTitle,
                          String title, String description, String sql, Actions actions, boolean scheduled,
                          String cronSchedule, int previewLimit, String emailTo, String emailSubject,
                          List<Parameter> parameters, QuerySchedule schedule, AttachmentType attachmentType,
                          String emailCc, String emailBody) {
            this(id, databaseId, databaseTitle, title, description, sql, actions, scheduled,
                    cronSchedule, previewLimit, emailTo, emailSubject, parameters, schedule, attachmentType,
                    emailCc, emailBody, null);
        }
        public SavedQuery(long id, long databaseId, String databaseTitle,
                          String title, String description, String sql, Actions actions, boolean scheduled,
                          String cronSchedule, int previewLimit, String emailTo, String emailSubject,
                          List<Parameter> parameters, QuerySchedule schedule, AttachmentType attachmentType) {
            this(id, databaseId, databaseTitle, title, description, sql, actions, scheduled,
                    cronSchedule, previewLimit, emailTo, emailSubject, parameters, schedule, attachmentType, null, null);
        }
        public SavedQuery(long id, long databaseId, String databaseTitle,
                          String title, String description, String sql, Actions actions, boolean scheduled,
                          String cronSchedule, int previewLimit, String emailTo, String emailSubject,
                          List<Parameter> parameters, QuerySchedule schedule) {
            this(id, databaseId, databaseTitle, title, description, sql, actions, scheduled,
                    cronSchedule, previewLimit, emailTo, emailSubject, parameters, schedule, AttachmentType.XLSX);
        }
        public SavedQuery(long id, long databaseId, String databaseTitle,
                          String title, String description, String sql, Actions actions, boolean scheduled,
                          String cronSchedule, int previewLimit, String emailTo, String emailSubject, List<Parameter> parameters) {
            this(id, databaseId, databaseTitle, title, description, sql, actions, scheduled,
                    cronSchedule, previewLimit, emailTo, emailSubject, parameters, null, AttachmentType.XLSX);
        }
        public QueryCard card() {
            return new QueryCard(id, title, description, actions, scheduled, cronSchedule, parameters, schedule, queryColor);
        }
        public String effectiveCron() { return schedule == null ? cronSchedule : schedule.cron(); }
        public String scheduleKey() { return schedule == null ? "" : schedule.toJson(); }
        public boolean permits(Action action) {
            return switch (action) {
                case PREVIEW, CSV, XLSX -> true;
                case EMAIL -> scheduled;
            };
        }
    }
    public record RunRequest(Map<String, String> parameters) {}
    public record Result(List<String> columns, List<List<Object>> rows, boolean truncated) {}
}
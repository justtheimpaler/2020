package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;

@Component
public class ParameterValidator {
    public static class InvalidParameters extends RuntimeException {
        private final Map<String, String> errors;
        public InvalidParameters(Map<String, String> errors) {
            super("Please correct the query parameters");
            this.errors = Map.copyOf(errors);
        }
        public Map<String, String> errors() { return errors; }
    }

    public MapSqlParameterSource validate(List<Parameter> definitions, Map<String, String> submitted) {
        var values = submitted == null ? Map.<String, String>of() : submitted;
        var errors = new LinkedHashMap<String, String>();
        var bindings = new MapSqlParameterSource();
        values.keySet().stream().filter(name -> definitions.stream().noneMatch(parameter ->
                        parameter.type() == ParameterType.YEAR_MONTH || parameter.type() == ParameterType.YEAR_MONTH_RANGE
                                ? parameter.type().bindingNames(parameter.name()).contains(name)
                                : parameter.name().equals(name)))
                .forEach(name -> errors.put(name, "Unknown parameter"));
        for (var parameter : definitions) {
            String value = submittedValue(parameter, values);
            int sqlType = switch (parameter.type()) {
                case STRING, STRING_SELECT_ONE_RADIO, STRING_SELECT_ONE_DROPDOWN, STRING_SELECT_MANY -> Types.VARCHAR;
                case NUMERIC, NUMERIC_SELECT_ONE_RADIO, NUMERIC_SELECT_ONE_DROPDOWN, NUMERIC_SELECT_MANY -> Types.NUMERIC;
                case DATE, DATE_RANGE -> Types.DATE;
                case DATETIME, DATE_TIME_RANGE -> Types.TIMESTAMP;
                case BOOLEAN -> Types.BOOLEAN;
                case YEAR, YEAR_MONTH, YEAR_MONTH_RANGE, YEAR_RANGE, SET_OF_WEEKDAYS, WEEKDAY, MONTH -> Types.INTEGER;
                case TIME, TIME_RANGE -> Types.TIME;
            };
            if (value == null || value.isBlank()) {
                if (parameter.required()) errors.put(parameter.name(), "This parameter is required");
                parameter.type().bindingNames(parameter.name()).forEach(name -> bindings.addValue(name, null, sqlType));
                continue;
            }
            try {
                if (parameter.type().supportsMaxLength()) {
                    int maximumLength = parameter.maxLength() == null ? 4096 : Math.min(4096, parameter.maxLength());
                    if (value.length() > maximumLength) throw new IllegalArgumentException("Value is too long");
                }
                if (parameter.type().supportsPattern() && parameter.pattern() != null
                        && !Pattern.matches(parameter.pattern(), value)) {
                    throw new IllegalArgumentException("Value does not match the required format");
                }
                if (parameter.type().selectOne()) {
                    var choices = ParameterChoices.parse(parameter.type(), parameter.optionValues());
                    if (parameter.type().numericSelectOne()) {
                        var number = new BigDecimal(value);
                        if (choices.stream().map(BigDecimal::new).noneMatch(choice -> choice.compareTo(number) == 0))
                            throw new IllegalArgumentException("Select one of the listed values");
                        bindings.addValue(parameter.name(), number, sqlType);
                    } else {
                        if (!choices.contains(value)) throw new IllegalArgumentException("Select one of the listed values");
                        bindings.addValue(parameter.name(), value, sqlType);
                    }
                    continue;
                }
                if (parameter.type().selectMany()) {
                    var choices = ParameterChoices.parse(parameter.type(), parameter.optionValues());
                    var selected = ParameterChoices.parseSubmitted(parameter.type(), value);
                    var selectedValues = new java.util.ArrayList<Object>(selected.size());
                    var seen = new LinkedHashSet<String>();
                    for (String token : selected) {
                        String item = parameter.type().numericSelectChoice() ? token.trim() : token;
                        if (item.isEmpty()) throw new IllegalArgumentException("Select one or more listed values");
                        if (parameter.type().numericSelectChoice()) {
                            var number = new BigDecimal(item);
                            if (choices.stream().map(BigDecimal::new).noneMatch(choice -> choice.compareTo(number) == 0))
                                throw new IllegalArgumentException("Select only listed values");
                            String key = number.stripTrailingZeros().toString();
                            if (!seen.add(key)) throw new IllegalArgumentException("Select each value only once");
                            selectedValues.add(number);
                        } else {
                            if (!choices.contains(item)) throw new IllegalArgumentException("Select only listed values");
                            if (!seen.add(item)) throw new IllegalArgumentException("Select each value only once");
                            selectedValues.add(item);
                        }
                    }
                    bindings.addValue(parameter.name(), List.copyOf(selectedValues), sqlType);
                    continue;
                }
                if (parameter.type().range()) {
                    String[] endpoints = value.split("/", -1);
                    if (endpoints.length != 2 || endpoints[0].isBlank() || endpoints[1].isBlank())
                        throw new IllegalArgumentException("Enter both range endpoints separated by /");
                    Comparable<?> from = temporal(parameter.type(), endpoints[0]);
                    Comparable<?> to = temporal(parameter.type(), endpoints[1]);
                    if (compare(from, to) > 0) throw new IllegalArgumentException("From must not exceed To");
                    if (parameter.type() == ParameterType.YEAR_MONTH_RANGE) {
                        YearMonth fromYearMonth = YearMonth.from((LocalDate) from);
                        YearMonth toYearMonth = YearMonth.from((LocalDate) to);
                        bindings.addValue(parameter.name() + "_from_year", fromYearMonth.getYear(), sqlType);
                        bindings.addValue(parameter.name() + "_from_month", fromYearMonth.getMonthValue(), sqlType);
                        bindings.addValue(parameter.name() + "_to_year", toYearMonth.getYear(), sqlType);
                        bindings.addValue(parameter.name() + "_to_month", toYearMonth.getMonthValue(), sqlType);
                    } else {
                        bindings.addValue(parameter.name() + "_from", from, sqlType);
                        bindings.addValue(parameter.name() + "_to", to, sqlType);
                    }
                    continue;
                }
                if (parameter.type() == ParameterType.YEAR_MONTH) {
                    LocalDate yearMonth = (LocalDate) temporal(parameter.type(), value);
                    bindings.addValue(parameter.name() + "_year", yearMonth.getYear(), sqlType);
                    bindings.addValue(parameter.name() + "_month", yearMonth.getMonthValue(), sqlType);
                    continue;
                }
                Object typed = switch (parameter.type()) {
                    case STRING -> value;
                    case NUMERIC -> {
                        BigDecimal number = new BigDecimal(value);
                        if (parameter.minimum() != null && number.compareTo(parameter.minimum()) < 0)
                            throw new IllegalArgumentException("Minimum value is " + parameter.minimum());
                        if (parameter.maximum() != null && number.compareTo(parameter.maximum()) > 0)
                            throw new IllegalArgumentException("Maximum value is " + parameter.maximum());
                        yield number;
                    }
                    case DATE, DATETIME, TIME -> temporal(parameter.type(), value);
                    case YEAR -> {
                        int year = (Integer) temporal(parameter.type(), value);
                        BigDecimal minimum = parameter.minimum() == null ? DEFAULT_YEAR_MINIMUM : parameter.minimum();
                        BigDecimal maximum = parameter.maximum() == null ? DEFAULT_YEAR_MAXIMUM : parameter.maximum();
                        BigDecimal number = BigDecimal.valueOf(year);
                        if (number.compareTo(minimum) < 0)
                            throw new IllegalArgumentException("Minimum year is " + minimum.stripTrailingZeros().toPlainString());
                        if (number.compareTo(maximum) > 0)
                            throw new IllegalArgumentException("Maximum year is " + maximum.stripTrailingZeros().toPlainString());
                        yield year;
                    }
                    case WEEKDAY -> weekday(value);
                    case MONTH -> month(value);
                    case SET_OF_WEEKDAYS -> weekdays(value);
                    case BOOLEAN -> {
                        if (!value.equals("true") && !value.equals("false"))
                            throw new IllegalArgumentException("Enter true or false");
                        yield Boolean.valueOf(value);
                    }
                    default -> throw new IllegalArgumentException("Unsupported parameter type");
                };
                bindings.addValue(parameter.name(), typed, sqlType);
            } catch (IllegalArgumentException | java.time.DateTimeException ex) {
                errors.put(parameter.name(), ex instanceof java.time.DateTimeException
                        ? "Enter a valid ISO date, date/time, year-month, or time" : ex.getMessage());
            }
        }
        if (!errors.isEmpty()) throw new InvalidParameters(errors);
        return bindings;
    }

    private static String submittedValue(Parameter parameter, Map<String, String> values) {
        return switch (parameter.type()) {
            case YEAR_MONTH -> yearMonthValue(values, parameter.name());
            case YEAR_MONTH_RANGE -> {
                String from = yearMonthValue(values, parameter.name() + "_from");
                String to = yearMonthValue(values, parameter.name() + "_to");
                yield from.isBlank() && to.isBlank() ? "" : from + "/" + to;
            }
            default -> values.get(parameter.name());
        };
    }

    private static String yearMonthValue(Map<String, String> values, String prefix) {
        String year = values.get(prefix + "_year");
        String month = values.get(prefix + "_month");
        year = year == null ? "" : year;
        month = month == null ? "" : month;
        return year.isBlank() && month.isBlank() ? "" : year + "-" + month;
    }

    private static Comparable<?> temporal(ParameterType type, String value) {
        return switch (type) {
            case DATE, DATE_RANGE -> LocalDate.parse(value);
            case DATETIME, DATE_TIME_RANGE -> LocalDateTime.parse(value);
            case YEAR, YEAR_RANGE -> {
                if (!value.matches("[0-9]{1,4}") || Integer.parseInt(value) < 1)
                    throw new IllegalArgumentException("Enter a year from 0001 to 9999");
                yield Integer.valueOf(value);
            }
            case YEAR_MONTH, YEAR_MONTH_RANGE -> {
                if (!value.matches("[0-9]{4}-[0-9]{2}") || value.startsWith("0000"))
                    throw new IllegalArgumentException("Enter a year-month from 0001-01 to 9999-12");
                yield YearMonth.parse(value).atDay(1);
            }
            case TIME, TIME_RANGE -> LocalTime.parse(value);
            default -> throw new IllegalArgumentException("Unsupported temporal parameter type");
        };
    }

    private static int compare(Comparable<?> from, Comparable<?> to) {
        return switch (from) {
            case LocalDate date -> date.compareTo((LocalDate) to);
            case LocalDateTime dateTime -> dateTime.compareTo((LocalDateTime) to);
            case LocalTime time -> time.compareTo((LocalTime) to);
            case Integer year -> year.compareTo((Integer) to);
            default -> throw new IllegalArgumentException("Unsupported range type");
        };
    }

    private static List<Integer> weekdays(String value) {
        var days = new LinkedHashSet<Integer>();
        for (String token : value.split(",", -1)) {
            if (!token.matches("[1-7]")) throw new IllegalArgumentException("Select weekdays from Monday (1) to Sunday (7)");
            if (!days.add(Integer.valueOf(token))) throw new IllegalArgumentException("Select each weekday only once");
        }
        return days.stream().sorted().toList();
    }

    private static int weekday(String value) {
        if (!value.matches("[1-7]"))
            throw new IllegalArgumentException("Select a weekday from Monday (1) to Sunday (7)");
        return Integer.parseInt(value);
    }

    private static int month(String value) {
        if (!value.matches("(?:[1-9]|1[0-2])"))
            throw new IllegalArgumentException("Select a month from January (1) to December (12)");
        return Integer.parseInt(value);
    }
}
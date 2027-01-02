package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;

import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;

class ParameterTypesTests {
    private final ParameterValidator validator = new ParameterValidator();

    private Parameter parameter(ParameterType type, boolean required) {
        String choices = type.selectChoice() ? (type.numericSelectChoice() ? "1,2.5,10" : "Open,Closed,Pending") : null;
        return new Parameter(1, "value", "Value", type, required, null, null, null, null, choices);
    }

    private Map<String, String> submitted(ParameterType type, String value) {
        if (type == ParameterType.YEAR_MONTH) {
            String[] parts = value.split("-", -1);
            return Map.of("value_year", parts[0], "value_month", parts.length > 1 ? parts[1] : "");
        }
        if (type == ParameterType.YEAR_MONTH_RANGE) {
            String[] endpoints = value.split("/", -1);
            String[] from = endpoints[0].split("-", -1);
            String[] to = (endpoints.length > 1 ? endpoints[1] : "").split("-", -1);
            return Map.of("value_from_year", from[0], "value_from_month", from.length > 1 ? from[1] : "",
                    "value_to_year", to[0], "value_to_month", to.length > 1 ? to[1] : "");
        }
        return Map.of("value", value);
    }

    static Stream<Arguments> supportedValues() {
        return Stream.of(
                Arguments.of(ParameterType.NUMERIC, "42.75", Types.NUMERIC, new java.math.BigDecimal("42.75"), null),
                Arguments.of(ParameterType.DATE, "2026-03-14", Types.DATE, LocalDate.of(2026, 3, 14), null),
                Arguments.of(ParameterType.DATETIME, "2026-03-14T09:26", Types.TIMESTAMP,
                        LocalDateTime.of(2026, 3, 14, 9, 26), null),
                Arguments.of(ParameterType.YEAR, "2026", Types.INTEGER, 2026, null),
                Arguments.of(ParameterType.YEAR, "1900", Types.INTEGER, 1900, null),
                Arguments.of(ParameterType.TIME, "08:30:15", Types.TIME, LocalTime.of(8, 30, 15), null),
                Arguments.of(ParameterType.WEEKDAY, "1", Types.INTEGER, 1, null),
                Arguments.of(ParameterType.WEEKDAY, "7", Types.INTEGER, 7, null),
                Arguments.of(ParameterType.MONTH, "1", Types.INTEGER, 1, null),
                Arguments.of(ParameterType.MONTH, "12", Types.INTEGER, 12, null),
                Arguments.of(ParameterType.DATE_RANGE, "2024-02-29/2026-12-31", Types.DATE,
                        LocalDate.of(2024, 2, 29), LocalDate.of(2026, 12, 31)),
                Arguments.of(ParameterType.DATE_TIME_RANGE, "2026-01-01T08:30/2026-01-02T09:45", Types.TIMESTAMP,
                        LocalDateTime.of(2026, 1, 1, 8, 30), LocalDateTime.of(2026, 1, 2, 9, 45)),
                Arguments.of(ParameterType.YEAR_RANGE, "1/9999", Types.INTEGER, 1, 9999),
                Arguments.of(ParameterType.TIME_RANGE, "08:30/17:00", Types.TIME,
                        LocalTime.of(8, 30), LocalTime.of(17, 0)),
                Arguments.of(ParameterType.TIME_RANGE, "00:00/00:00", Types.TIME,
                        LocalTime.MIDNIGHT, LocalTime.MIDNIGHT),
                Arguments.of(ParameterType.SET_OF_WEEKDAYS, "7,1,3", Types.INTEGER, List.of(1, 3, 7), null),
                Arguments.of(ParameterType.STRING_SELECT_MANY, "Open,Pending", Types.VARCHAR, List.of("Open", "Pending"), null),
                Arguments.of(ParameterType.NUMERIC_SELECT_MANY, "2.5,10", Types.NUMERIC,
                        List.of(new java.math.BigDecimal("2.5"), new java.math.BigDecimal("10")), null));
    }

    @ParameterizedTest
    @MethodSource("supportedValues")
    void bindsNewTypesAsPreparedStatementValues(ParameterType type, String value, int sqlType, Object from, Object to) {
        var result = validator.validate(List.of(parameter(type, true)), Map.of("value", value));
        if (type.range()) {
            assertEquals(from, result.getValue("value_from"));
            assertEquals(to, result.getValue("value_to"));
            assertEquals(sqlType, result.getSqlType("value_from"));
            assertEquals(sqlType, result.getSqlType("value_to"));
            assertFalse(result.hasValue("value"));
            var parsed = NamedParameterUtils.parseSqlStatement("select :value_from, :value_to");
            assertEquals("select ?, ?", NamedParameterUtils.substituteNamedParameters(parsed, result));
            var arguments = NamedParameterUtils.buildValueArray(parsed, result, null);
            assertEquals(from, assertInstanceOf(SqlParameterValue.class, arguments[0]).getValue());
            assertEquals(to, assertInstanceOf(SqlParameterValue.class, arguments[1]).getValue());
        } else {
            assertEquals(from, result.getValue("value"));
            assertEquals(sqlType, result.getSqlType("value"));
            var parsed = NamedParameterUtils.parseSqlStatement("select :value");
            var argument = assertInstanceOf(SqlParameterValue.class,
                    NamedParameterUtils.buildValueArray(parsed, result, null)[0]);
            assertEquals(from, argument.getValue());
            assertEquals(sqlType, argument.getSqlType());
        }
    }

    @Test
    void bindsYearMonthValuesUsingSeparateIntegerPlaceholders() {
        var single = validator.validate(List.of(parameter(ParameterType.YEAR_MONTH, true)),
                Map.of("value_year", "2026", "value_month", "02"));
        assertEquals(2026, single.getValue("value_year"));
        assertEquals(2, single.getValue("value_month"));
        assertEquals(Types.INTEGER, single.getSqlType("value_year"));
        assertEquals(Types.INTEGER, single.getSqlType("value_month"));
        assertFalse(single.hasValue("value"));

        var singleSql = NamedParameterUtils.parseSqlStatement("select :value_year, :value_month");
        assertEquals("select ?, ?", NamedParameterUtils.substituteNamedParameters(singleSql, single));
        assertArrayEquals(new Object[] { 2026, 2 }, java.util.Arrays.stream(
                NamedParameterUtils.buildValueArray(singleSql, single, null))
                .map(argument -> ((SqlParameterValue) argument).getValue()).toArray());

        var range = validator.validate(List.of(parameter(ParameterType.YEAR_MONTH_RANGE, true)), Map.of(
                "value_from_year", "2026", "value_from_month", "01",
                "value_to_year", "2026", "value_to_month", "12"));
        assertEquals(2026, range.getValue("value_from_year"));
        assertEquals(1, range.getValue("value_from_month"));
        assertEquals(2026, range.getValue("value_to_year"));
        assertEquals(12, range.getValue("value_to_month"));
        var rangeSql = NamedParameterUtils.parseSqlStatement(
                "select :value_from_year, :value_from_month, :value_to_year, :value_to_month");
        assertEquals("select ?, ?, ?, ?", NamedParameterUtils.substituteNamedParameters(rangeSql, range));

        assertThrows(ParameterValidator.InvalidParameters.class, () -> validator.validate(
                List.of(parameter(ParameterType.YEAR_MONTH, true)), Map.of("value_year", "2026")));
    }

    @ParameterizedTest
    @EnumSource(ParameterType.class)
    void preservesRequiredAndOptionalSemantics(ParameterType type) {
        var definitions = List.of(parameter(type, false));
        for (var values : List.of(Map.<String, String>of(), submitted(type, ""), submitted(type, "   "))) {
            var bindings = validator.validate(definitions, values);
            for (String name : type.bindingNames("value")) {
                assertTrue(bindings.hasValue(name));
                assertNull(bindings.getValue(name));
                assertNotEquals(Integer.MIN_VALUE, bindings.getSqlType(name));
            }
            assertTrue(assertThrows(ParameterValidator.InvalidParameters.class,
                    () -> validator.validate(List.of(parameter(type, true)), values)).errors().containsKey("value"));
        }
    }

    @Test
    void enforcesDefaultAndConfiguredYearBounds() {
        var defaults = List.of(parameter(ParameterType.YEAR, true));
        assertEquals(1900, validator.validate(defaults, Map.of("value", "1900")).getValue("value"));
        assertEquals(2100, validator.validate(defaults, Map.of("value", "2100")).getValue("value"));
        assertTrue(assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(defaults, Map.of("value", "1899"))).errors().get("value").contains("Minimum year is 1900"));
        assertTrue(assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(defaults, Map.of("value", "2101"))).errors().get("value").contains("Maximum year is 2100"));

        var custom = List.of(new Parameter(1, "value", "Value", ParameterType.YEAR, true,
                null, null, new java.math.BigDecimal("2020"), new java.math.BigDecimal("2030")));
        assertEquals(2020, validator.validate(custom, Map.of("value", "2020")).getValue("value"));
        assertEquals(2030, validator.validate(custom, Map.of("value", "2030")).getValue("value"));
        assertTrue(assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(custom, Map.of("value", "2019"))).errors().get("value").contains("Minimum year is 2020"));
        assertTrue(assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(custom, Map.of("value", "2031"))).errors().get("value").contains("Maximum year is 2030"));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {"DATE", "DATE_RANGE", "DATETIME", "DATE_TIME_RANGE"})
    void ignoresCustomPatternsForDateAndDateTimeTypes(ParameterType type) {
        String value = switch (type) {
            case DATE -> "2026-01-01";
            case DATE_RANGE -> "2026-01-01/2026-12-31";
            case DATETIME -> "2026-01-01T23:59";
            case DATE_TIME_RANGE -> "2026-01-01T00:00/2026-01-02T23:59";
            default -> throw new IllegalArgumentException("Unexpected parameter type");
        };
        var definition = new Parameter(1, "value", "Value", type, true, "^never-matches$", null, null, null);

        var bindings = validator.validate(List.of(definition), Map.of("value", value));

        assertTrue(type.bindingNames("value").stream().allMatch(bindings::hasValue));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {"TIME", "TIME_RANGE"})
    void ignoresCustomPatternsAndMaximumLengthForTimeTypes(ParameterType type) {
        String value = type == ParameterType.TIME ? "08:30" : "08:30/17:00";
        var definition = new Parameter(1, "value", "Value", type, true, "^never-matches$", 1, null, null);

        var bindings = validator.validate(List.of(definition), Map.of("value", value));

        assertTrue(type.bindingNames("value").stream().allMatch(bindings::hasValue));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {"YEAR", "YEAR_MONTH"})
    void ignoresCustomPatternsAndMaximumLengthForYearTypes(ParameterType type) {
        String value = type == ParameterType.YEAR ? "2026" : "2026-03";
        var definition = new Parameter(1, "value", "Value", type, true, "^never-matches$", 1, null, null);

        var bindings = validator.validate(List.of(definition), submitted(type, value));

        assertTrue(type.bindingNames("value").stream().allMatch(bindings::hasValue));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {"SET_OF_WEEKDAYS", "YEAR_RANGE", "YEAR_MONTH_RANGE"})
    void ignoresCustomPatternsAndMaximumLengthForWeekdayAndYearRanges(ParameterType type) {
        String value = switch (type) {
            case SET_OF_WEEKDAYS -> "1,3,7";
            case YEAR_RANGE -> "2026/2027";
            case YEAR_MONTH_RANGE -> "2026-01/2026-12";
            default -> throw new IllegalArgumentException("Unexpected parameter type");
        };
        var definition = new Parameter(1, "value", "Value", type, true, "^never-matches$", 1, null, null);

        var bindings = validator.validate(List.of(definition), submitted(type, value));

        assertTrue(type.bindingNames("value").stream().allMatch(bindings::hasValue));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {"DATE", "DATE_RANGE", "DATETIME", "DATE_TIME_RANGE"})
    void ignoresMaximumLengthForDateAndDateTimeTypes(ParameterType type) {
        String value = switch (type) {
            case DATE -> "2026-01-01";
            case DATE_RANGE -> "2026-01-01/2026-12-31";
            case DATETIME -> "2026-01-01T23:59";
            case DATE_TIME_RANGE -> "2026-01-01T00:00/2026-01-02T23:59";
            default -> throw new IllegalArgumentException("Unexpected parameter type");
        };
        var definition = new Parameter(1, "value", "Value", type, true, null, 1, null, null);

        var bindings = validator.validate(List.of(definition), Map.of("value", value));

        assertTrue(type.bindingNames("value").stream().allMatch(bindings::hasValue));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {
            "STRING_SELECT_ONE_RADIO", "NUMERIC_SELECT_ONE_RADIO",
            "STRING_SELECT_ONE_DROPDOWN", "NUMERIC_SELECT_ONE_DROPDOWN",
            "STRING_SELECT_MANY", "NUMERIC_SELECT_MANY"})
    void ignoresCustomPatternsForChoiceTypes(ParameterType type) {
        String choices = type.numericSelectChoice() ? "1,2.5,10" : "Open,Closed,Pending";
        String value = type.selectMany()
                ? (type.numericSelectChoice() ? "2.5,10" : "Open,Pending")
                : (type.numericSelectChoice() ? "2.5" : "Closed");
        var definition = new Parameter(1, "value", "Value", type, true, "^never-matches$", null, null, null, choices);

        var bindings = validator.validate(List.of(definition), Map.of("value", value));

        assertTrue(bindings.hasValue("value"));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {
            "STRING_SELECT_ONE_RADIO", "NUMERIC_SELECT_ONE_RADIO",
            "STRING_SELECT_ONE_DROPDOWN", "NUMERIC_SELECT_ONE_DROPDOWN",
            "STRING_SELECT_MANY", "NUMERIC_SELECT_MANY"})
    void ignoresMaximumLengthForChoiceTypes(ParameterType type) {
        String choices = type.numericSelectChoice() ? "1,2.5,10" : "Open,Closed,Pending";
        String value = type.selectMany()
                ? (type.numericSelectChoice() ? "2.5,10" : "Open,Pending")
                : (type.numericSelectChoice() ? "2.5" : "Closed");
        var definition = new Parameter(1, "value", "Value", type, true, null, 1, null, null, choices);

        var bindings = validator.validate(List.of(definition), Map.of("value", value));

        assertTrue(bindings.hasValue("value"));
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {
            "STRING_SELECT_ONE_RADIO", "STRING_SELECT_ONE_DROPDOWN", "STRING_SELECT_MANY"})
    void parsesQuotedCommasAndDoubledQuotesForStringChoices(ParameterType type) {
        String options = "North,\"East, West\",\"The \"\"best\"\" value\"";
        var choices = ParameterChoices.parse(type, options);
        assertEquals(List.of("North", "East, West", "The \"best\" value"), choices);
        assertEquals(options, ParameterChoices.normalize(type, options));

        var definition = new Parameter(1, "value", "Value", type, true, null, null, null, null, options);
        String selection = type.selectMany() ? "\"East, West\",\"The \"\"best\"\" value\"" : "East, West";
        var bindings = validator.validate(List.of(definition), Map.of("value", selection));
        assertEquals(type.selectMany() ? List.of("East, West", "The \"best\" value") : "East, West",
                bindings.getValue("value"));
    }

    @Test
    void rejectsMalformedQuotedStringChoicesAndSelections() {
        assertThrows(IllegalArgumentException.class,
                () -> ParameterChoices.parse(ParameterType.STRING_SELECT_ONE_DROPDOWN, "Open,\"East, West"));
        var definition = new Parameter(1, "value", "Value", ParameterType.STRING_SELECT_MANY, true,
                null, null, null, null, "Open,Closed");
        assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(List.of(definition), Map.of("value", "\"Open,Closed")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "YEAR|0", "YEAR|10000", "YEAR|2026.5", "YEAR|-1", "YEAR|2e3",
            "YEAR_MONTH|2026-13", "YEAR_MONTH|2026-00", "YEAR_MONTH|0000-01", "YEAR_MONTH|2026-1",
            "TIME|24:00", "TIME|08:60", "TIME|8:30", "TIME|12:00Z",
            "DATE_RANGE|2026-12-31/2026-01-01", "DATE_RANGE|2026-02-29/2026-03-01",
            "DATE_RANGE|2026-01-01/", "DATE_RANGE|/2026-01-01", "DATE_RANGE|2026-01-01/2026-02-01/2026-03-01",
            "DATE_TIME_RANGE|2026-01-01T12:00/2026-01-01T11:00", "DATE_TIME_RANGE|2026-01-01/2026-01-02",
            "YEAR_RANGE|2026/2025", "YEAR_RANGE|2026/", "YEAR_MONTH_RANGE|2026-12/2026-01",
            "TIME_RANGE|23:00/01:00", "TIME_RANGE|08:00/25:00",
            "SET_OF_WEEKDAYS|0", "SET_OF_WEEKDAYS|8", "SET_OF_WEEKDAYS|1,1", "SET_OF_WEEKDAYS|1,",
            "SET_OF_WEEKDAYS|Monday", "SET_OF_WEEKDAYS|1); select 1;--",
            "WEEKDAY|0", "WEEKDAY|8", "WEEKDAY|01", "WEEKDAY|Monday",
            "MONTH|0", "MONTH|13", "MONTH|01", "MONTH|January"
    })
    void rejectsMalformedValuesAndPartialOrReversedRanges(ParameterType type, String value) {
        for (boolean required : List.of(false, true)) {
            assertTrue(assertThrows(ParameterValidator.InvalidParameters.class,
                    () -> validator.validate(List.of(parameter(type, required)), submitted(type, value)))
                    .errors().containsKey("value"));
        }
    }

    @Test
    void mapsLegacyDatabaseHourTypesToCanonicalTimeTypes() {
        assertEquals(ParameterType.TIME, ParameterType.fromDatabase("HOUR"));
        assertEquals(ParameterType.TIME_RANGE, ParameterType.fromDatabase("HOUR_RANGE"));
        assertEquals("TIME", ParameterType.TIME.databaseValue());
        assertEquals("TIME_RANGE", ParameterType.TIME_RANGE.databaseValue());
        assertEquals("TIME", ParameterType.fromDatabase("TIME").name());
        assertEquals("TIME_RANGE", ParameterType.fromDatabase("TIME_RANGE").name());
    }

    @Test
    void expandsWeekdayListsIntoIndividualBoundValues() {
        var bindings = validator.validate(List.of(parameter(ParameterType.SET_OF_WEEKDAYS, true)), Map.of("value", "1,3,7"));
        var parsed = NamedParameterUtils.parseSqlStatement("select 1 where 1 in (:value)");
        assertEquals("select 1 where 1 in (?, ?, ?)", NamedParameterUtils.substituteNamedParameters(parsed, bindings));
    }

    @Test
    void expandsMultiChoiceValuesIntoTypedInBindings() {
        var strings = new Parameter(1, "value", "Value", ParameterType.STRING_SELECT_MANY, true,
                null, null, null, null, "Open,Closed,Pending");
        var stringBindings = validator.validate(List.of(strings), Map.of("value", "Open,Pending"));
        var parsed = NamedParameterUtils.parseSqlStatement("select 1 where status in (:value)");
        assertEquals("select 1 where status in (?, ?)", NamedParameterUtils.substituteNamedParameters(parsed, stringBindings));
        var stringArguments = NamedParameterUtils.buildValueArray(parsed, stringBindings, null);
        var stringArgument = assertInstanceOf(SqlParameterValue.class, stringArguments[0]);
        assertEquals(List.of("Open", "Pending"), stringArgument.getValue());
        assertEquals(Types.VARCHAR, stringArgument.getSqlType());

        var numbers = new Parameter(1, "value", "Value", ParameterType.NUMERIC_SELECT_MANY, true,
                null, null, null, null, "1,2.50,10");
        var numberBindings = validator.validate(List.of(numbers), Map.of("value", "2.5,10"));
        var numberArguments = NamedParameterUtils.buildValueArray(parsed, numberBindings, null);
        var numberArgument = assertInstanceOf(SqlParameterValue.class, numberArguments[0]);
        assertEquals(List.of(new java.math.BigDecimal("2.5"), new java.math.BigDecimal("10")), numberArgument.getValue());
        assertEquals(Types.NUMERIC, numberArgument.getSqlType());
    }

    @Test
    void rejectsUnknownDuplicateAndEmptyMultiChoiceSelections() {
        var parameter = new Parameter(1, "value", "Value", ParameterType.NUMERIC_SELECT_MANY, false,
                null, null, null, null, "1,2.5,10");
        for (String value : List.of("3", "1,1.0", "1,", ",1")) {
            assertTrue(assertThrows(ParameterValidator.InvalidParameters.class,
                    () -> validator.validate(List.of(parameter), Map.of("value", value))).errors().containsKey("value"));
        }
    }

    @ParameterizedTest
    @EnumSource(value = ParameterType.class, names = {
            "STRING_SELECT_ONE_RADIO", "NUMERIC_SELECT_ONE_RADIO",
            "STRING_SELECT_ONE_DROPDOWN", "NUMERIC_SELECT_ONE_DROPDOWN"})
    void bindsOnlyListedSingleChoicesWithTheCorrectSqlType(ParameterType type) {
        boolean numeric = type.numericSelectOne();
        String choices = numeric ? "1, 2.50, 10" : "Open, Closed, Pending";
        String selected = numeric ? "2.5" : "Closed";
        Object expected = numeric ? new java.math.BigDecimal("2.5") : "Closed";
        int sqlType = numeric ? Types.NUMERIC : Types.VARCHAR;
        var parameter = new Parameter(1, "value", "Value", type, true, null, null, null, null, choices);

        var bindings = validator.validate(List.of(parameter), Map.of("value", selected));

        assertEquals(expected, bindings.getValue("value"));
        assertEquals(sqlType, bindings.getSqlType("value"));
        var parsed = NamedParameterUtils.parseSqlStatement("select :value");
        var argument = assertInstanceOf(SqlParameterValue.class, NamedParameterUtils.buildValueArray(parsed, bindings, null)[0]);
        assertEquals(expected, argument.getValue());
        assertEquals(sqlType, argument.getSqlType());
        assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(List.of(parameter), Map.of("value", numeric ? "3" : "Unknown")));
        var optional = new Parameter(1, "value", "Value", type, false, null, null, null, null, choices);
        assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(List.of(optional), Map.of("value", numeric ? "3" : "Unknown")));
    }

    @Test
    void keepsRangeRulesAndRejectsUnknownSubmittedBindings() {
        var parameter = new Parameter(1, "value", "Value", ParameterType.YEAR_RANGE, true, "[0-9]{4}/[0-9]{4}", 9, null, null);
        var fullRange = validator.validate(List.of(parameter), Map.of("value", "1/9999"));
        assertEquals(1, fullRange.getValue("value_from"));
        assertEquals(9999, fullRange.getValue("value_to"));
        assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(List.of(parameter), Map.of("value", "2027/2026")));
        assertThrows(ParameterValidator.InvalidParameters.class,
                () -> validator.validate(List.of(parameter), Map.of("value", "2026/2027", "value_from", "2025")));
        var shortValue = new Parameter(1, "value", "Value", ParameterType.YEAR_RANGE, true, null, 3, null, null);
        assertEquals(2026, validator.validate(List.of(shortValue), Map.of("value", "2026/2027")).getValue("value_from"));
    }
}
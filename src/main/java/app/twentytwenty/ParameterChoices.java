package app.twentytwenty;

import static app.twentytwenty.QueryModels.ParameterType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ParameterChoices {
    static final int MAX_VALUES_LENGTH = 4096;
    static final int MAX_CHOICES = 100;

    private ParameterChoices() {}

    static List<String> parse(ParameterType type, String optionValues) {
        if (!type.selectChoice()) return List.of();
        if (optionValues == null || optionValues.isBlank())
            throw new IllegalArgumentException("Enter a comma-separated list of choices");
        if (optionValues.length() > MAX_VALUES_LENGTH)
            throw new IllegalArgumentException("Choice list must not exceed " + MAX_VALUES_LENGTH + " characters");
        var parts = stringChoice(type) ? parseQuotedValues(optionValues) : List.of(optionValues.split(",", -1));
        if (parts.size() > MAX_CHOICES)
            throw new IllegalArgumentException("At most " + MAX_CHOICES + " choices are allowed");
        var values = new ArrayList<String>(parts.size());
        Set<String> seen = new HashSet<>();
        for (String part : parts) {
            String value = stringChoice(type) ? part : part.trim();
            if (value.isEmpty()) throw new IllegalArgumentException("Choices must not be empty");
            String key = value;
            if (type.numericSelectChoice()) {
                try { key = new BigDecimal(value).stripTrailingZeros().toString(); }
                catch (NumberFormatException exception) { throw new IllegalArgumentException("Numeric choices must be valid numbers"); }
            }
            if (!seen.add(key)) throw new IllegalArgumentException("Choices must not contain duplicates");
            values.add(value);
        }
        return List.copyOf(values);
    }

    static String normalize(ParameterType type, String optionValues) {
        if (!type.selectChoice()) return null;
        var values = parse(type, optionValues);
        return stringChoice(type) ? String.join(",", values.stream().map(ParameterChoices::quoteIfNeeded).toList())
                : String.join(",", values);
    }

    static List<String> parseSubmitted(ParameterType type, String value) {
        if (type == ParameterType.STRING_SELECT_MANY) return parseQuotedValues(value);
        return List.of(value.split(",", -1));
    }

    private static boolean stringChoice(ParameterType type) {
        return type == ParameterType.STRING_SELECT_ONE_RADIO || type == ParameterType.STRING_SELECT_ONE_DROPDOWN
                || type == ParameterType.STRING_SELECT_MANY;
    }

    private static List<String> parseQuotedValues(String raw) {
        var values = new ArrayList<String>();
        int index = 0;
        while (true) {
            while (index < raw.length() && Character.isWhitespace(raw.charAt(index))) index++;
            String value;
            if (index < raw.length() && raw.charAt(index) == '"') {
                index++;
                var quoted = new StringBuilder();
                boolean closed = false;
                while (index < raw.length()) {
                    char current = raw.charAt(index++);
                    if (current != '"') quoted.append(current);
                    else if (index < raw.length() && raw.charAt(index) == '"') {
                        quoted.append('"');
                        index++;
                    } else { closed = true; break; }
                }
                if (!closed) throw malformedQuotes();
                value = quoted.toString();
                while (index < raw.length() && Character.isWhitespace(raw.charAt(index))) index++;
                if (index < raw.length() && raw.charAt(index) != ',') throw malformedQuotes();
            } else {
                int start = index;
                while (index < raw.length() && raw.charAt(index) != ',') {
                    if (raw.charAt(index) == '"') throw malformedQuotes();
                    index++;
                }
                value = raw.substring(start, index).strip();
            }
            values.add(value);
            if (index == raw.length()) break;
            index++; // comma
            if (index == raw.length()) { values.add(""); break; }
        }
        return List.copyOf(values);
    }

    private static IllegalArgumentException malformedQuotes() {
        return new IllegalArgumentException("Use double quotes for choices containing commas, and double embedded quotes");
    }

    private static String quoteIfNeeded(String value) {
        return value.contains(",") || value.contains("\"") || !value.equals(value.strip())
                ? "\"" + value.replace("\"", "\"\"") + "\"" : value;
    }
}

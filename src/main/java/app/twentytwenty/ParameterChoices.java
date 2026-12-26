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
        String[] parts = optionValues.split(",", -1);
        if (parts.length > MAX_CHOICES)
            throw new IllegalArgumentException("At most " + MAX_CHOICES + " choices are allowed");
        var values = new ArrayList<String>(parts.length);
        Set<String> seen = new HashSet<>();
        for (String part : parts) {
            String value = part.trim();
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
        return type.selectChoice() ? String.join(",", parse(type, optionValues)) : null;
    }
}

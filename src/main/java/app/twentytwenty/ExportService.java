package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import org.dhatim.fastexcel.Workbook;
import org.springframework.stereotype.Service;

@Service
public class ExportService {
    public byte[] csv(Result result) {
        var csv = new StringBuilder("\uFEFF");
        csv.append(csvLine(result.columns())).append("\r\n");
        for (var row : result.rows()) csv.append(csvLine(row)).append("\r\n");
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String csvLine(List<?> values) {
        return values.stream().map(value -> {
            String text = value == null ? "" : value.toString();
            // Protect spreadsheet clients while preserving genuine numeric values.
            if (!(value instanceof Number) && (text.stripLeading().matches("(?s)^[=+@-].*")
                    || text.startsWith("\t") || text.startsWith("\r") || text.startsWith("\n"))) {
                text = "'" + text;
            }
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }).collect(Collectors.joining(","));
    }

    public byte[] xlsx(Result result) throws IOException {
        var output = new ByteArrayOutputStream();
        try (var workbook = new Workbook(output, "20/20", "1.0")) {
            var sheet = workbook.newWorksheet("Results");
            for (int column = 0; column < result.columns().size(); column++) {
                sheet.value(0, column, result.columns().get(column));
            }
            if (!result.columns().isEmpty()) sheet.range(0, 0, 0, result.columns().size() - 1).style().bold().set();
            for (int row = 0; row < result.rows().size(); row++) {
                var values = result.rows().get(row);
                for (int column = 0; column < values.size(); column++) {
                    Object value = values.get(column);
                    if (value == null) continue;
                    if (value instanceof Number number) {
                        // Excel only preserves 15 significant digits; keep larger numbers as text.
                        if (number.toString().replaceAll("[^0-9]", "").length() > 15)
                            sheet.value(row + 1, column, number.toString());
                        else sheet.value(row + 1, column, number.doubleValue());
                    } else if (value instanceof Boolean bool) {
                        sheet.value(row + 1, column, bool);
                    } else {
                        String text = value.toString();
                        sheet.value(row + 1, column, text.substring(0, Math.min(text.length(), 32767)));
                    }
                }
            }
        }
        return output.toByteArray();
    }
}
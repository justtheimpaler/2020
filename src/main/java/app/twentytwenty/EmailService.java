package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;

import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailService {
    private final EmailQueue queue;
    private final ExportService exports;
    private final String from;

    public EmailService(EmailQueue queue, ExportService exports,
                        @Value("${app.email-from:reports@example.com}") String from) {
        this.queue = queue;
        this.exports = exports;
        this.from = from;
    }

    public long queue(SavedQuery query, Result result) throws IOException {
        String sender = field(from, "Email sender", 200);
        String recipients = recipients(query.emailTo(), true, "Email recipients");
        String cc = recipients(query.emailCc(), false, "CC");
        if (query.emailBody() != null && query.emailBody().length() > 1000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email body must contain at most 1000 characters");
        String subject = field(query.emailSubject() == null || query.emailSubject().isBlank()
                ? query.title() : query.emailSubject(), "Email subject", 200);
        String body = "20/20 query: " + query.title() + "\nRows: " + result.rows().size()
                + (result.truncated() ? "\nThe configured row limit was reached; results are truncated." : "");
        if (query.emailBody() != null && !query.emailBody().isBlank())
            body = query.emailBody().strip() + "\n\n" + body;
        byte[] attachment = switch (query.attachmentType()) {
            case CSV -> exports.csv(result);
            case XLSX -> exports.xlsx(result);
        };
        return queue.enqueue(sender, recipients, cc, subject, body,
                "query-" + query.id() + "." + query.attachmentType().name().toLowerCase(java.util.Locale.ROOT), attachment);
    }

    private String recipients(String value, boolean required, String label) {
        try { return EmailRecipients.normalize(value, required); }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + ": " + exception.getMessage());
        }
    }

    private String field(String value, String label, int maximumLength) {
        if (value == null || value.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " is not configured");
        value = value.trim();
        if (value.length() > maximumLength || value.contains("\r") || value.contains("\n"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    label + " must contain at most " + maximumLength + " characters and no line breaks");
        return value;
    }
}
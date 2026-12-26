package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

class EmailServiceTests {
    private final EmailQueue queue = mock(EmailQueue.class);
    private final ExportService exports = mock(ExportService.class);
    private final EmailService service = new EmailService(queue, exports, "reports@example.com");
    private final Result result = new Result(List.of("amount"), List.of(List.of(12)), true);

    private SavedQuery query(String recipients, String subject) {
        return query(recipients, subject, AttachmentType.XLSX);
    }

    private SavedQuery query(String recipients, String subject, AttachmentType attachmentType) {
        return query(recipients, subject, attachmentType, null, null);
    }

    private SavedQuery query(String recipients, String subject, AttachmentType attachmentType, String cc, String body) {
        return new SavedQuery(101, 1, "Accounting", "accounting", "Account balances", "Balances", "select 1",
                new Actions(true, false, false, false), true, "0 0 8 * * ?", 100, recipients, subject, List.of(), null, attachmentType, cc, body);
    }

    @Test
    void queuesCsvWithMatchingExtensionWhileBothDownloadsRemainAvailable() throws Exception {
        byte[] attachment = new ExportService().csv(result);
        when(exports.csv(result)).thenReturn(attachment);
        when(queue.enqueue(anyString(), anyString(), anyString(), anyString(), anyString(), eq("query-101.csv"), same(attachment))).thenReturn(43L);
        var query = query("reports@example.com", "Daily", AttachmentType.CSV);
        assertTrue(query.permits(Action.EMAIL));
        assertTrue(query.permits(Action.CSV));
        assertTrue(query.permits(Action.XLSX));
        assertEquals(43L, service.queue(query, result));
        verify(exports).csv(result);
        verify(exports, never()).xlsx(any());
        verify(queue).enqueue(eq("reports@example.com"), eq("reports@example.com"), eq(""), eq("Daily"),
                contains("results are truncated"), eq("query-101.csv"), same(attachment));
    }

    @Test
    void queuesMetadataNormalizedRecipientsAttachmentAndTruncationNote() throws Exception {
        byte[] attachment = {1, 2, 3};
        when(exports.xlsx(result)).thenReturn(attachment);
        String body = "20/20 query: Account balances\nRows: 1\nThe configured row limit was reached; results are truncated.";
        when(queue.enqueue("reports@example.com", "one@example.com,two@example.com", "", "Daily report", body,
                "query-101.xlsx", attachment)).thenReturn(42L);

        assertEquals(42L, service.queue(query(" one@example.com , two@example.com ", "Daily report"), result));

        verify(queue).enqueue("reports@example.com", "one@example.com,two@example.com", "", "Daily report", body,
                "query-101.xlsx", attachment);
        verifyNoMoreInteractions(queue);
    }

    @Test
    void usesQueryTitleWhenSubjectIsMissingOrBlank() throws Exception {
        for (String subject : new String[] {null, "   "})
            service.queue(query("reports@example.com", subject), result);
        verify(queue, times(2)).enqueue(eq("reports@example.com"), eq("reports@example.com"), eq(""),
                eq("Account balances"), anyString(), eq("query-101.xlsx"), any());
    }

    @Test
    void queuesNormalizedCcAndCustomBodyWithoutLosingReportWarnings() throws Exception {
        service.queue(query(" one@example.com , two@example.com ", "Daily", AttachmentType.XLSX,
                " audit@example.com , owner@example.com ", "Please review.\nThank you."), result);
        verify(queue).enqueue(eq("reports@example.com"), eq("one@example.com,two@example.com"),
                eq("audit@example.com,owner@example.com"), eq("Daily"),
                eq("Please review.\nThank you.\n\n20/20 query: Account balances\nRows: 1\nThe configured row limit was reached; results are truncated."),
                eq("query-101.xlsx"), any());
        assertEquals("", EmailRecipients.normalize(null, false));
        assertEquals("", EmailRecipients.normalize("   ", false));
        assertEquals("first.last+reports@sub.example.com",
                EmailRecipients.normalize(" first.last+reports@sub.example.com ", true));
    }

    @Test
    void rejectsMalformedToCcAndOversizedBodyBeforeExporting() {
        for (String invalid : List.of("not-an-email", "user@", "@example.com", "one@example.com;two@example.com",
                "Name <one@example.com>", ",one@example.com", "one@example.com,,two@example.com",
                "one@example.com,", "one@example..com", "one@-example.com", "one@example-.com",
                "one@example.c_om", "one@" + "x".repeat(64) + ".com", "\r\n", "x".repeat(201))) {
            assertThrows(ResponseStatusException.class,
                    () -> service.queue(query(invalid, "Daily", AttachmentType.XLSX, "audit@example.com", null), result));
            assertThrows(ResponseStatusException.class,
                    () -> service.queue(query("one@example.com", "Daily", AttachmentType.XLSX, invalid, null), result));
        }
        assertThrows(ResponseStatusException.class, () -> service.queue(
                query("one@example.com", "Daily", AttachmentType.XLSX, "", "x".repeat(1001)), result));
        verifyNoInteractions(queue, exports);
    }

    @Test
    void rejectsMissingEmptyOverlongAndHeaderInjectionMetadataBeforeExporting() {
        for (String recipients : new String[] {null, " ", "one@example.com,", "one@example.com\r\nBcc: other@example.com", "x".repeat(201)})
            assertEquals(400, assertThrows(ResponseStatusException.class,
                    () -> service.queue(query(recipients, "Daily"), result)).getStatusCode().value());
        for (String subject : List.of("x".repeat(201), "Daily\nBcc: other@example.com"))
            assertThrows(ResponseStatusException.class, () -> service.queue(query("reports@example.com", subject), result));
        assertThrows(ResponseStatusException.class, () -> new EmailService(queue, exports, " ")
                .queue(query("reports@example.com", "Daily"), result));
        verifyNoInteractions(queue, exports);
    }

    @Test
    void doesNotEnqueueWhenWorkbookGenerationFails() throws Exception {
        when(exports.xlsx(result)).thenThrow(new IOException("Workbook failed"));
        assertThrows(IOException.class, () -> service.queue(query("reports@example.com", "Daily"), result));
        verifyNoInteractions(queue);
    }

    @Test
    void propagatesDatabaseFailureWithoutClaimingDelivery() throws Exception {
        when(queue.enqueue(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenThrow(new DataAccessResourceFailureException("Queue unavailable"));
        assertThrows(DataAccessResourceFailureException.class,
                () -> service.queue(query("reports@example.com", "Daily"), result));
    }

    private EmailQueue repository(JdbcTemplate jdbc, TransactionTemplate transaction) {
        when(transaction.execute(any())).thenAnswer(invocation -> invocation
                .<TransactionCallback<Long>>getArgument(0).doInTransaction(mock(TransactionStatus.class)));
        return new EmailQueue(jdbc, transaction);
    }

    @Test
    void insertsSubmittedEmailAndBinaryAttachmentInsideOneTransaction() {
        var jdbc = mock(JdbcTemplate.class);
        var transaction = mock(TransactionTemplate.class);
        var repository = repository(jdbc, transaction);
        byte[] attachment = {1, 2, 3};
        when(jdbc.queryForObject(startsWith("insert into public.email"), eq(Long.class),
                eq("from@example.com"), eq("O'Reilly report"), eq("to@example.com"), eq("cc@example.com"), eq("Body"))).thenReturn(42L);

        assertEquals(42L, repository.enqueue("from@example.com", "to@example.com", "cc@example.com", "O'Reilly report", "Body", "report.xlsx", attachment));

        verify(transaction).execute(any());
        verify(jdbc).queryForObject(contains("'SUBMITTED'"), eq(Long.class), eq("from@example.com"),
                eq("O'Reilly report"), eq("to@example.com"), eq("cc@example.com"), eq("Body"));
        verify(jdbc).update(startsWith("insert into public.attachment"), eq(42L), eq("report.xlsx"), same(attachment));
        verifyNoMoreInteractions(jdbc);
    }

    @Test
    void attachmentFailureEscapesTransactionCallbackForRollback() {
        var jdbc = mock(JdbcTemplate.class);
        var transaction = mock(TransactionTemplate.class);
        var repository = repository(jdbc, transaction);
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(), any(), any(), any(), any())).thenReturn(42L);
        when(jdbc.update(startsWith("insert into public.attachment"), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("Attachment failed"));

        assertThrows(DataIntegrityViolationException.class,
                () -> repository.enqueue("from", "to", "subject", "body", "report.xlsx", new byte[0]));
        verify(transaction).execute(any());
    }
}
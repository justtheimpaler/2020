package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.quartz.*;
import org.quartz.impl.StdSchedulerFactory;
import org.springframework.dao.DataAccessResourceFailureException;

class QuerySchedulerTests {
    private static final String CRON = "0 0 8 * * ?";
    private static final ZoneId SERVER_ZONE = ZoneId.of("America/Los_Angeles");
    private final CatalogRepository catalog = mock(CatalogRepository.class);
    private final QueryService queries = mock(QueryService.class);
    private final EmailService emails = mock(EmailService.class);
    private final Scheduler quartz = mock(Scheduler.class);
    private final QueryScheduler scheduler = new QueryScheduler(catalog, queries, emails, SERVER_ZONE, quartz);
    private final JobKey key = new JobKey("101", QueryScheduler.GROUP);
    private final TriggerKey triggerKey = new TriggerKey("101", QueryScheduler.GROUP);
    private final Result result = new Result(List.of("balance"), List.of(List.of(42)), false);

    private SavedQuery query(String cron) {
        return query(cron, true, true, "reports@example.com", List.of());
    }

    private SavedQuery query(String cron, boolean scheduled, boolean email, String recipient, List<Parameter> parameters) {
        return new SavedQuery(101, 1, "Accounting", "Balances", "Balances", "select 42 as balance",
                new Actions(true, true, true, email), scheduled, cron, 100, recipient, "Daily", parameters);
    }

    private CronTrigger trigger(String cron) {
        return TriggerBuilder.newTrigger().withIdentity(triggerKey).forJob(key)
                .withSchedule(CronScheduleBuilder.cronSchedule(cron).inTimeZone(java.util.TimeZone.getTimeZone(SERVER_ZONE)))
                .build();
    }

    private JobExecutionContext context(String cron) {
        var context = mock(JobExecutionContext.class);
        when(context.getMergedJobDataMap()).thenReturn(new JobDataMap(Map.of("queryId", 101L)));
        when(context.getTrigger()).thenReturn(trigger(cron));
        return context;
    }

    @Test
    void registersQuartzCronInServerZoneWithMissedRunsSkippedAndNoOverlap() throws Exception {
        when(catalog.scheduledQueries()).thenReturn(List.of(query(CRON)));

        scheduler.refresh();

        var job = ArgumentCaptor.forClass(JobDetail.class);
        var schedule = ArgumentCaptor.forClass(Trigger.class);
        verify(quartz).scheduleJob(job.capture(), schedule.capture());
        assertEquals(key, job.getValue().getKey());
        assertEquals(101L, job.getValue().getJobDataMap().getLong("queryId"));
        assertEquals(QueryScheduler.EmailJob.class, job.getValue().getJobClass());
        assertTrue(job.getValue().isConcurrentExecutionDisallowed());
        var cron = assertInstanceOf(CronTrigger.class, schedule.getValue());
        assertEquals(CRON, cron.getCronExpression());
        assertEquals(SERVER_ZONE, cron.getTimeZone().toZoneId());
        assertEquals(CronTrigger.MISFIRE_INSTRUCTION_DO_NOTHING, cron.getMisfireInstruction());
        verify(quartz, times(2)).getTrigger(triggerKey);
    }

    @Test
    void updatesChangedCronAndDeletesSchedulesRemovedFromCatalog() throws Exception {
        when(catalog.scheduledQueries()).thenReturn(List.of(query(CRON)));
        when(quartz.getTrigger(triggerKey)).thenReturn(trigger("0 0 9 * * ?"));
        var removed = new JobKey("999", QueryScheduler.GROUP);
        when(quartz.getJobKeys(any())).thenReturn(Set.of(key, removed));

        scheduler.refresh();

        verify(quartz).rescheduleJob(eq(triggerKey), any(CronTrigger.class));
        verify(quartz, times(2)).getTrigger(triggerKey);
        verify(quartz).deleteJob(removed);
        verify(quartz, never()).deleteJob(key);
        verify(quartz, never()).scheduleJob(any(JobDetail.class), any(Trigger.class));
    }

    @Test
    void leavesAnUnchangedTriggerInPlace() throws Exception {
        when(catalog.scheduledQueries()).thenReturn(List.of(query(CRON)));
        when(quartz.getTrigger(triggerKey)).thenReturn(trigger(CRON));
        when(quartz.getJobKeys(any())).thenReturn(Set.of(key));

        scheduler.refresh();

        verify(quartz, never()).rescheduleJob(any(), any());
        verify(quartz).getTrigger(triggerKey);
        verify(quartz, never()).scheduleJob(any(JobDetail.class), any(Trigger.class));
        verify(quartz, never()).deleteJob(any());
    }

    @Test
    void rejectsMissingBlankInvalidAndFiveFieldCronExpressions() throws Exception {
        for (String cron : Arrays.asList(null, "", "  ", "not-a-cron", "0 8 * * *", "0 60 8 * * ?",
                "0 0 8 * * *", "0 0 8 * * ? 2030 extra", " ".repeat(1001) + CRON)) {
            when(catalog.scheduledQueries()).thenReturn(List.of(query(cron)));
            scheduler.refresh();
        }
        verify(quartz, never()).scheduleJob(any(JobDetail.class), any(Trigger.class));
        verifyNoInteractions(queries, emails);
    }

    @Test
    void executionRejectsInvalidCronEvenWhenStaleTriggerTextMatches() {
        var job = new QueryScheduler.EmailJob(catalog, queries, emails);
        for (String cron : Arrays.asList(null, "", "  ", "not-a-cron", "0 8 * * *", "0 60 8 * * ?",
                "0 0 8 * * *", "0 0 8 * * ? 2030 extra", " ".repeat(1001) + CRON)) {
            when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query(cron)));
            var stale = mock(CronTrigger.class);
            when(stale.getCronExpression()).thenReturn(cron == null ? CRON : cron.trim());
            when(stale.getJobDataMap()).thenReturn(new JobDataMap());
            var context = mock(JobExecutionContext.class);
            when(context.getMergedJobDataMap()).thenReturn(new JobDataMap(Map.of("queryId", 101L)));
            when(context.getTrigger()).thenReturn(stale);
            assertDoesNotThrow(() -> job.execute(context));
        }
        verifyNoInteractions(queries, emails);
    }

    @Test
    void skipsIneligibleQueriesAndRemovesTheirPreviousSchedules() throws Exception {
        var parameter = new Parameter(1, "amount", "Amount", ParameterType.NUMERIC, true, null, null, null, null);
        when(catalog.scheduledQueries()).thenReturn(List.of(
                query(CRON, false, true, "reports@example.com", List.of()),
                query(CRON, true, true, " ", List.of()),
                query(CRON, true, true, null, List.of()),
                query(CRON, true, true, "reports@example.com", List.of(parameter))));
        when(quartz.getJobKeys(any())).thenReturn(Set.of(key));

        scheduler.refresh();

        verify(quartz).deleteJob(key);
        verify(quartz, never()).scheduleJob(any(JobDetail.class), any(Trigger.class));
    }

    @Test
    void scheduledQueriesEmailAutomaticallyRegardlessOfTheFormerPermissionFlag() throws Exception {
        var query = query(CRON, true, false, "reports@example.com", List.of());
        assertTrue(query.permits(Action.EMAIL));
        assertTrue(query.actions().email());
        when(catalog.scheduledQueries()).thenReturn(List.of(query));
        scheduler.refresh();
        verify(quartz).scheduleJob(any(JobDetail.class), any(Trigger.class));
        assertFalse(query(CRON, false, true, "reports@example.com", List.of()).permits(Action.EMAIL));
    }

    @Test
    void catalogOutageDoesNotEraseSchedules() {
        when(catalog.scheduledQueries()).thenThrow(new DataAccessResourceFailureException("private connection details"));

        assertDoesNotThrow(scheduler::refresh);

        verifyNoInteractions(quartz, queries, emails);
    }

    @Test
    void executesWithNoParametersAndQueuesTheResult() throws Exception {
        var query = query(CRON);
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query));
        when(queries.executeScheduled(query)).thenReturn(result);
        when(emails.queue(query, result)).thenReturn(42L);

        new QueryScheduler.EmailJob(catalog, queries, emails).execute(context(CRON));

        var order = inOrder(catalog, queries, emails);
        order.verify(catalog).scheduledQuery(101);
        order.verify(queries).executeScheduled(query);
        order.verify(emails).queue(query, result);
    }

    @Test
    void disabledDeletedAndChangedCronQueriesCannotRunFromStaleTriggers() throws Exception {
        var job = new QueryScheduler.EmailJob(catalog, queries, emails);
        when(catalog.scheduledQuery(101)).thenReturn(Optional.empty());
        job.execute(context(CRON));
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query("0 0 9 * * ?")));
        job.execute(context(CRON));
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query(CRON, false, true, "reports@example.com", List.of())));
        job.execute(context(CRON));

        verifyNoInteractions(queries, emails);
    }

    @Test
    void executionFailureNeverQueuesEmailOrImmediatelyRetries() {
        var query = query(CRON);
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query));
        when(queries.executeScheduled(query)).thenThrow(new IllegalStateException("private database details"));

        var exception = assertThrows(JobExecutionException.class,
                () -> new QueryScheduler.EmailJob(catalog, queries, emails).execute(context(CRON)));

        assertFalse(exception.refireImmediately());
        assertFalse(exception.getMessage().contains("private"));
        verifyNoInteractions(emails);
    }

    @Test
    void queueFailureDoesNotImmediatelyRetryPotentiallyCommittedEmail() throws Exception {
        var query = query(CRON);
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query));
        when(queries.executeScheduled(query)).thenReturn(result);
        when(emails.queue(query, result)).thenThrow(new DataAccessResourceFailureException("private queue details"));

        var exception = assertThrows(JobExecutionException.class,
                () -> new QueryScheduler.EmailJob(catalog, queries, emails).execute(context(CRON)));

        assertFalse(exception.refireImmediately());
        verify(emails, times(1)).queue(query, result);
    }

    @Test
    void lifecycleStartsCatalogRefreshAndShutsDownCleanly() throws Exception {
        scheduler.start();
        assertTrue(scheduler.isRunning());
        verify(quartz).setJobFactory(any());
        verify(quartz).start();
        verify(quartz).getTriggerKeys(any());
        var maintenance = ArgumentCaptor.forClass(Trigger.class);
        verify(quartz).scheduleJob(any(JobDetail.class), maintenance.capture());
        assertEquals(60_000L, assertInstanceOf(SimpleTrigger.class, maintenance.getValue()).getRepeatInterval());

        scheduler.stop();

        assertFalse(scheduler.isRunning());
        verify(quartz).shutdown(true);
    }

    @Test
    void realQuartzCronFiresAndUsesInjectedServices() throws Exception {
        var properties = new Properties();
        properties.setProperty("org.quartz.scheduler.instanceName", "query-scheduler-test-" + UUID.randomUUID());
        properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
        properties.setProperty("org.quartz.threadPool.threadCount", "1");
        properties.setProperty("org.quartz.threadPool.makeThreadsDaemons", "true");
        var realQuartz = new StdSchedulerFactory(properties).getScheduler();
        var service = new QueryScheduler(catalog, queries, emails, ZoneId.of("UTC"), realQuartz);
        var query = query("* * * * * ?");
        var queued = new CountDownLatch(1);
        when(catalog.scheduledQueries()).thenReturn(List.of(query));
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query));
        when(queries.executeScheduled(query)).thenReturn(result);
        when(emails.queue(query, result)).thenAnswer(invocation -> { queued.countDown(); return 42L; });
        try {
            service.start();
            assertTrue(queued.await(7, TimeUnit.SECONDS), "Quartz cron should execute and queue an email");
        } finally {
            service.stop();
        }
        assertTrue(realQuartz.isShutdown());
        verify(emails, atLeastOnce()).queue(query, result);
    }
}
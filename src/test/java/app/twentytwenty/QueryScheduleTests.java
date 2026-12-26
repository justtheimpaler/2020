package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static app.twentytwenty.QuerySchedule.Mode.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TimeZone;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.quartz.*;

class QueryScheduleTests {
    private static final QuerySchedule.Field ALL = new QuerySchedule.Field(QuerySchedule.Mode.ALL, null, null, null, null);
    private static QuerySchedule.Field values(Integer... values) {
        return new QuerySchedule.Field(VALUES, List.of(values), null, null, null);
    }
    private static QuerySchedule.Field range(int from, int to) {
        return new QuerySchedule.Field(RANGE, null, from, to, null);
    }
    private static QuerySchedule.Field every(int n) { return new QuerySchedule.Field(EVERY, null, null, null, n); }
    private static QuerySchedule.Field lastDay() { return new QuerySchedule.Field(LAST_DAY, null, null, null, null); }
    private static QuerySchedule daily() { return new QuerySchedule(ALL, values(8), values(0), ALL, ALL); }
    private static SavedQuery query(QuerySchedule schedule) {
        return new SavedQuery(101, 1, "Accounting", "accounting", "Balances", "", "select 1",
                new Actions(true, false, false, true), true, null, 100, "reports@example.com", "Daily", List.of(), schedule);
    }

    @Test
    void serializesAndCompilesAllSelectionsRangesAndPeriods() {
        var schedule = new QuerySchedule(range(1, 15), every(3), values(0, 15, 30, 45), range(1, 5), values(1, 6, 12));
        assertTrue(schedule.errors().isEmpty());
        assertEquals(schedule, QuerySchedule.fromJson(schedule.toJson()));
        assertEquals("0 0,15,30,45 0/3 1-15 1,6,12 ?", schedule.cron());
        assertTrue(CronExpression.isValidExpression(schedule.cron()));
        assertEquals("0 0 0 * * ?", new QuerySchedule(ALL, every(24), every(60), ALL, ALL).cron());
        for (int n = 1; n <= 24; n++)
            assertTrue(CronExpression.isValidExpression(new QuerySchedule(ALL, every(n), values(0), ALL, ALL).cron()));
        for (int n = 1; n <= 60; n++)
            assertTrue(CronExpression.isValidExpression(new QuerySchedule(ALL, values(8), every(n), ALL, ALL).cron()));
        assertEquals("0 0 8 * * ?", daily().cron());
    }

    @Test
    void validatesLegacyCronUsingQuartzIncludingOptionalYearAndSpecialDays() {
        assertFalse(QuerySchedule.isValidCron(null));
        for (String invalid : List.of("", "  ", "not a cron", "0 8 * * *", "0 60 8 * * ?",
                "0 0 24 * * ?", "0 0 8 * * *", "0 0 8 * * ? invalid",
                "0 0 8 * * ? 2030 extra", "x".repeat(1001)))
            assertFalse(QuerySchedule.isValidCron(invalid), invalid);
        for (String valid : List.of("0 0 8 * * ?", " 0 0 8 * * ? ", "0 0 8 * * ? 2030",
                "0 0/15 * * * ?", "0 0 8 L * ?", "0 0 8 15W * ?", "0 0 8 ? * MON#2",
                "0 0 8 ? * MON-FRI", "0 0 8 31 FEB ?"))
            assertTrue(QuerySchedule.isValidCron(valid), valid);
    }

    @Test
    void supportedStructuredFieldCombinationsAlwaysCompileToValidQuartz() {
        var days = List.of(ALL, values(31, 1, 15), range(1, 31), lastDay(),
                new QuerySchedule.Field(VALUES, List.of(), null, null, null, true),
                new QuerySchedule.Field(VALUES, List.of(31, 1), null, null, null, true));
        var hours = List.of(ALL, values(23, 0), range(0, 23), every(24), every(3));
        var minutes = List.of(ALL, values(59, 0), range(0, 59), every(60), every(7));
        var weekdays = List.of(ALL, values(7, 1), range(1, 5));
        var months = List.of(ALL, values(12, 1), range(1, 12));
        for (var day : days) for (var hour : hours) for (var minute : minutes)
            for (var weekday : weekdays) for (var month : months) {
                var schedule = new QuerySchedule(day, hour, minute, weekday, month);
                assertTrue(schedule.errors().isEmpty(), schedule::toJson);
                var cron = schedule.cron();
                assertTrue(CronExpression.isValidExpression(cron), cron);
                assertTrue(QuerySchedule.isValidCron(cron), cron);
            }
    }

    @Test
    void lastDayFollowsMonthLengthsLeapYearsAndTheConfiguredTimeZone() throws Exception {
        var schedule = new QuerySchedule(lastDay(), values(8), values(0), ALL, ALL);
        assertTrue(schedule.errors().isEmpty());
        assertEquals(schedule, QuerySchedule.fromJson(schedule.toJson()));
        assertEquals("0 0 8 L * ?", schedule.cron());
        var cron = new CronExpression(schedule.cron());
        cron.setTimeZone(TimeZone.getTimeZone("America/New_York"));
        var after = Date.from(Instant.parse("2027-01-01T00:00:00Z"));
        for (String expected : List.of("2027-01-31T13:00:00Z", "2027-02-28T13:00:00Z",
                "2027-03-31T12:00:00Z", "2027-04-30T12:00:00Z")) {
            after = cron.getNextValidTimeAfter(after);
            assertEquals(Instant.parse(expected), after.toInstant());
        }
        assertEquals(Instant.parse("2028-02-29T13:00:00Z"),
                cron.getNextValidTimeAfter(Date.from(Instant.parse("2028-02-01T00:00:00Z"))).toInstant());
    }

    @Test
    void lastDayCanBeSelectedAloneOrTogetherWithNumberedDays() throws Exception {
        var selectedLastDay = new QuerySchedule.Field(VALUES, List.of(), null, null, null, true);
        var monthEnd = new QuerySchedule(selectedLastDay, values(8), values(0), ALL, ALL);
        assertTrue(monthEnd.errors().isEmpty());
        assertEquals(new QuerySchedule(lastDay(), values(8), values(0), ALL, ALL).cron(), monthEnd.cron());
        assertEquals(monthEnd, QuerySchedule.fromJson(monthEnd.toJson()));

        var days = new QuerySchedule.Field(VALUES, List.of(31, 1, 15), null, null, null, true);
        var schedule = new QuerySchedule(days, values(8), values(0), ALL, ALL);
        assertTrue(schedule.errors().isEmpty());
        assertEquals(schedule, QuerySchedule.fromJson(schedule.toJson()));
        assertEquals("0 0 8 1,15,31,L * ?", schedule.cron());
        var cron = new CronExpression(schedule.cron());
        cron.setTimeZone(TimeZone.getTimeZone("America/New_York"));
        var after = Date.from(Instant.parse("2027-01-16T00:00:00Z"));
        for (String expected : List.of("2027-01-31T13:00:00Z", "2027-02-01T13:00:00Z",
                "2027-02-15T13:00:00Z", "2027-02-28T13:00:00Z", "2027-03-01T13:00:00Z")) {
            after = cron.getNextValidTimeAfter(after);
            assertEquals(Instant.parse(expected), after.toInstant());
        }
        assertEquals(Instant.parse("2028-02-29T13:00:00Z"),
                cron.getNextValidTimeAfter(Date.from(Instant.parse("2028-02-16T00:00:00Z"))).toInstant());
    }

    @Test
    void lastDayCheckboxRetainsMonthAndWeekdayRestrictions() {
        var days = new QuerySchedule.Field(VALUES, List.of(15), null, null, null, true);
        var schedule = new QuerySchedule(days, values(8), values(0), values(1), values(2, 5));
        var zone = TimeZone.getTimeZone("UTC");
        var trigger = TriggerBuilder.newTrigger().startAt(Date.from(Instant.parse("2027-02-16T00:00:00Z")))
                .withSchedule(CronScheduleBuilder.cronSchedule(schedule.cron()).inTimeZone(zone)).build();
        ((org.quartz.spi.OperableTrigger) trigger).computeFirstFireTime(schedule.calendar(zone));
        assertEquals(Instant.parse("2027-05-31T08:00:00Z"), trigger.getNextFireTime().toInstant());
    }

    @Test
    void lastDayCheckboxIsRejectedForOtherFieldsAndDoesNotMaskInvalidDays() {
        var selected = new QuerySchedule.Field(VALUES, List.of(1), null, null, null, true);
        for (var schedule : List.of(new QuerySchedule(ALL, selected, values(0), ALL, ALL),
                new QuerySchedule(ALL, values(8), selected, ALL, ALL),
                new QuerySchedule(ALL, values(8), values(0), selected, ALL),
                new QuerySchedule(ALL, values(8), values(0), ALL, selected))) {
            assertFalse(schedule.errors().isEmpty());
            assertThrows(IllegalArgumentException.class, schedule::cron);
        }
        for (var days : List.of(List.of(0), List.of(32), List.of(1, 1))) {
            var field = new QuerySchedule.Field(VALUES, days, null, null, null, true);
            assertFalse(new QuerySchedule(field, values(8), values(0), ALL, ALL).errors().isEmpty());
        }
        var unselected = new QuerySchedule.Field(VALUES, List.of(), null, null, null, false);
        assertFalse(new QuerySchedule(unselected, values(8), values(0), ALL, ALL).errors().isEmpty());
        assertEquals(daily(), QuerySchedule.fromJson("""
                {"dayOfMonth":{"mode":"ALL"},"hour":{"mode":"VALUES","values":[8]},
                 "minute":{"mode":"VALUES","values":[0]},"weekday":{"mode":"ALL"},"month":{"mode":"ALL"}}
                """));
    }

    @Test
    void lastDayRemainsSubjectToMonthAndWeekdayRestrictions() {
        var schedule = new QuerySchedule(lastDay(), values(8), values(0), values(1), values(2, 5));
        var zone = TimeZone.getTimeZone("UTC");
        var trigger = TriggerBuilder.newTrigger().startAt(Date.from(Instant.parse("2027-01-01T00:00:00Z")))
                .withSchedule(CronScheduleBuilder.cronSchedule(schedule.cron()).inTimeZone(zone)).build();
        ((org.quartz.spi.OperableTrigger) trigger).computeFirstFireTime(schedule.calendar(zone));
        // February ends on Sunday; May ends on Monday. Do not shift to a business day.
        assertEquals(Instant.parse("2027-05-31T08:00:00Z"), trigger.getNextFireTime().toInstant());
    }

    @Test
    void lastDayIsRejectedOutsideTheDayOfMonthField() {
        for (var schedule : List.of(new QuerySchedule(ALL, lastDay(), values(0), ALL, ALL),
                new QuerySchedule(ALL, values(8), lastDay(), ALL, ALL),
                new QuerySchedule(ALL, values(8), values(0), lastDay(), ALL),
                new QuerySchedule(ALL, values(8), values(0), ALL, lastDay()))) {
            assertFalse(schedule.errors().isEmpty());
            assertThrows(IllegalArgumentException.class, schedule::cron);
            assertThrows(IllegalArgumentException.class, () -> schedule.calendar(TimeZone.getTimeZone("UTC")));
        }
    }

    @Test
    void acceptsLongListsWithoutTheOldCronColumnLimit() {
        var schedule = new QuerySchedule(values(1, 31), range(0, 23),
                new QuerySchedule.Field(VALUES, IntStream.range(0, 60).boxed().toList(), null, null, null), values(1, 7), range(1, 12));
        assertTrue(schedule.cron().length() > 120);
        assertTrue(CronExpression.isValidExpression(schedule.cron()));
    }

    @Test
    void rejectsMissingFieldsEmptySelectionsInvalidRangesAndDisallowedPeriods() {
        for (var field : List.of(values(), values(0), values(32), values(1, 1), range(10, 5), every(2), ALL)) {
            var schedule = new QuerySchedule(field == ALL ? null : field, values(8), values(0), ALL, ALL);
            assertTrue(schedule.errors().containsKey("schedule.dayOfMonth"));
            assertThrows(IllegalArgumentException.class, schedule::cron);
        }
        for (var field : List.of(every(0), every(25), values(24), range(-1, 8)))
            assertTrue(new QuerySchedule(ALL, field, values(0), ALL, ALL).errors().containsKey("schedule.hour"));
        assertFalse(new QuerySchedule(ALL, ALL, every(61), ALL, ALL).errors().isEmpty());
        assertFalse(new QuerySchedule(ALL, ALL, ALL, values(0), ALL).errors().isEmpty());
        assertFalse(new QuerySchedule(ALL, ALL, ALL, ALL, values(13)).errors().isEmpty());
        assertNull(QuerySchedule.fromJson(null));
        assertFalse(QuerySchedule.fromJson("{\"unexpected\":true}").errors().isEmpty());
    }

    @Test
    void intersectsMonthDayAndMondayFirstWeekdayFiltersInTheConfiguredZone() {
        var schedule = new QuerySchedule(values(1), values(8), values(0), values(1), values(1, 2));
        var zone = TimeZone.getTimeZone("America/New_York");
        var calendar = schedule.calendar(zone);
        assertTrue(calendar.isTimeIncluded(Instant.parse("2027-02-01T13:00:00Z").toEpochMilli()));
        assertFalse(calendar.isTimeIncluded(Instant.parse("2027-01-03T13:00:00Z").toEpochMilli()));
        var trigger = TriggerBuilder.newTrigger().startAt(Date.from(Instant.parse("2027-01-01T00:00:00Z")))
                .withSchedule(CronScheduleBuilder.cronSchedule(schedule.cron()).inTimeZone(zone)).build();
        ((org.quartz.spi.OperableTrigger) trigger).computeFirstFireTime(calendar);
        assertEquals(Instant.parse("2027-02-01T13:00:00Z"), trigger.getNextFireTime().toInstant());
        var sunday = new QuerySchedule(ALL, ALL, ALL, values(7), ALL).calendar(zone);
        assertTrue(sunday.isTimeIncluded(Instant.parse("2027-01-03T13:00:00Z").toEpochMilli()));
        assertFalse(sunday.isTimeIncluded(Instant.parse("2027-02-01T13:00:00Z").toEpochMilli()));
    }

    @Test
    void realQuartzRefreshesWeekdayOnlyChangesAndRemovesCalendarsWithSchedules() throws Exception {
        var properties = new java.util.Properties();
        properties.setProperty("org.quartz.scheduler.instanceName", "schedule-calendar-test-" + java.util.UUID.randomUUID());
        properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
        properties.setProperty("org.quartz.threadPool.threadCount", "1");
        var quartz = new org.quartz.impl.StdSchedulerFactory(properties).getScheduler();
        var catalog = mock(CatalogRepository.class);
        var service = new QueryScheduler(catalog, mock(QueryService.class), mock(EmailService.class), ZoneId.of("UTC"), quartz);
        var monday = new QuerySchedule(ALL, values(8), values(0), values(1), ALL);
        var sunday = new QuerySchedule(ALL, values(8), values(0), values(7), ALL);
        var key = new TriggerKey("101", QueryScheduler.GROUP);
        try {
            when(catalog.scheduledQueries()).thenReturn(List.of(query(monday)));
            service.refresh();
            var trigger = (CronTrigger) quartz.getTrigger(key);
            assertNotNull(trigger.getNextFireTime());
            assertEquals(monday.toJson(), trigger.getJobDataMap().getString("schedule"));
            when(catalog.scheduledQueries()).thenReturn(List.of(query(sunday)));
            service.refresh();
            var updated = (CronTrigger) quartz.getTrigger(key);
            assertEquals(trigger.getCronExpression(), updated.getCronExpression());
            assertEquals(sunday.toJson(), updated.getJobDataMap().getString("schedule"));
            assertTrue(quartz.getCalendar("query-emails-101").isTimeIncluded(Instant.parse("2027-01-03T08:00:00Z").toEpochMilli()));
            when(catalog.scheduledQueries()).thenReturn(List.of());
            service.refresh();
            assertNull(quartz.getTrigger(key));
            assertNull(quartz.getCalendar("query-emails-101"));
        } finally { quartz.shutdown(true); }
    }

    @Test
    void registersCalendarAndRejectsChangedWeekdaysEvenWhenCronIsUnchanged() throws Exception {
        var catalog = mock(CatalogRepository.class);
        var queries = mock(QueryService.class);
        var emails = mock(EmailService.class);
        var quartz = mock(Scheduler.class);
        var schedule = new QuerySchedule(ALL, values(8), values(0), range(1, 5), ALL);
        when(catalog.scheduledQueries()).thenReturn(List.of(query(schedule), query(new QuerySchedule(null, null, null, null, null))));
        new QueryScheduler(catalog, queries, emails, ZoneId.of("UTC"), quartz).refresh();
        verify(quartz).addCalendar(eq("query-emails-101"), any(org.quartz.impl.calendar.WeeklyCalendar.class), eq(true), eq(false));
        var trigger = ArgumentCaptor.forClass(Trigger.class);
        verify(quartz).scheduleJob(any(JobDetail.class), trigger.capture());
        assertEquals("query-emails-101", trigger.getValue().getCalendarName());
        var context = mock(JobExecutionContext.class);
        when(context.getMergedJobDataMap()).thenReturn(new JobDataMap(Map.of("queryId", 101L)));
        when(context.getTrigger()).thenReturn(trigger.getValue());
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(query(daily())));
        var job = new QueryScheduler.EmailJob(catalog, queries, emails);
        job.execute(context);
        verifyNoInteractions(queries, emails);
        var current = query(schedule);
        when(catalog.scheduledQuery(101)).thenReturn(Optional.of(current));
        var result = new Result(List.of("n"), List.of(List.of(1)), false);
        when(queries.executeScheduled(current)).thenReturn(result);
        job.execute(context);
        verify(emails).queue(current, result);
    }
}
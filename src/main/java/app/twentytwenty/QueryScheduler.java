package app.twentytwenty;

import static app.twentytwenty.QueryModels.*;
import static org.quartz.JobBuilder.newJob;
import static org.quartz.TriggerBuilder.newTrigger;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.TimeZone;
import java.util.TreeSet;
import org.quartz.*;
import org.quartz.impl.StdSchedulerFactory;
import org.quartz.impl.matchers.GroupMatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
public class QueryScheduler implements SmartLifecycle {
    static final String GROUP = "query-emails";
    private static final Logger log = LoggerFactory.getLogger(QueryScheduler.class);
    private final CatalogRepository catalog;
    private final QueryService queries;
    private final EmailService emails;
    private final Scheduler scheduler;
    private final TimeZone timeZone;
    private volatile boolean running;

    @Autowired
    public QueryScheduler(CatalogRepository catalog, QueryService queries, EmailService emails) throws SchedulerException {
        this(catalog, queries, emails, ZoneId.systemDefault(), createScheduler());
    }

    QueryScheduler(CatalogRepository catalog, QueryService queries, EmailService emails,
                   ZoneId timeZone, Scheduler scheduler) {
        this.catalog = catalog;
        this.queries = queries;
        this.emails = emails;
        this.timeZone = TimeZone.getTimeZone(timeZone);
        this.scheduler = scheduler;
    }

    private static Scheduler createScheduler() throws SchedulerException {
        var properties = new Properties();
        properties.setProperty("org.quartz.scheduler.instanceName", "twenty-twenty-query-emails");
        properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
        properties.setProperty("org.quartz.threadPool.threadCount", "2");
        properties.setProperty("org.quartz.threadPool.makeThreadsDaemons", "true");
        properties.setProperty("org.quartz.jobStore.class", "org.quartz.simpl.RAMJobStore");
        return new StdSchedulerFactory(properties).getScheduler();
    }

    @Override
    public void start() {
        if (running) return;
        try {
            scheduler.setJobFactory((bundle, ignored) -> {
                if (bundle.getJobDetail().getJobClass() == EmailJob.class)
                    return new EmailJob(catalog, queries, emails);
                if (bundle.getJobDetail().getJobClass() == RefreshJob.class)
                    return new RefreshJob(this);
                throw new SchedulerException("Unsupported query scheduler job");
            });
            refresh();
            scheduler.scheduleJob(newJob(RefreshJob.class).withIdentity("catalog-refresh", "query-maintenance").build(),
                    newTrigger().withIdentity("catalog-refresh", "query-maintenance")
                            .startAt(Date.from(Instant.now().plusSeconds(60)))
                            .withSchedule(SimpleScheduleBuilder.simpleSchedule().withIntervalInSeconds(60)
                                    .repeatForever().withMisfireHandlingInstructionNextWithRemainingCount()).build());
            scheduler.start();
            logScheduledEvents();
            running = true;
        } catch (SchedulerException exception) {
            stop();
            throw new IllegalStateException("Could not start the query email scheduler", exception);
        }
    }

    private void logScheduledEvents() {
        try {
            var triggerKeys = new TreeSet<>(scheduler.getTriggerKeys(GroupMatcher.anyTriggerGroup()));
            log.info("Quartz started with {} scheduled event(s)", triggerKeys.size());
            for (var triggerKey : triggerKeys) {
                var trigger = scheduler.getTrigger(triggerKey);
                if (trigger == null) continue;
                var schedule = trigger instanceof CronTrigger cron
                        ? "cron=" + cron.getCronExpression() + " timezone=" + cron.getTimeZone().getID()
                        : trigger instanceof SimpleTrigger simple
                                ? "interval=" + simple.getRepeatInterval() + "ms repeatCount=" + simple.getRepeatCount()
                                : trigger.getClass().getSimpleName();
                log.info("Quartz scheduled event: trigger={} job={} {} nextFireTime={}", triggerKey,
                        trigger.getJobKey(), schedule, trigger.getNextFireTime());
            }
        } catch (SchedulerException exception) {
            log.warn("Could not list Quartz scheduled events at startup ({})", exception.getClass().getSimpleName());
        }
    }

    synchronized void refresh() {
        try {
            // Read first: an unavailable catalog must not erase the existing schedules.
            var scheduled = catalog.scheduledQueries();
            var desired = new HashSet<JobKey>();
            for (var query : scheduled) {
                if (!eligible(query)) {
                    log.warn("Skipping query {}: scheduled email configuration or Quartz cron is invalid", query.id());
                    continue;
                }
                var key = new JobKey(Long.toString(query.id()), GROUP);
                var triggerKey = new TriggerKey(key.getName(), GROUP);
                desired.add(key);
                try {
                    var existing = scheduler.getTrigger(triggerKey);
                    String calendarName = GROUP + "-" + key.getName();
                    var builder = newTrigger().withIdentity(triggerKey).forJob(key)
                            .usingJobData("schedule", query.scheduleKey());
                    if (query.schedule() != null) {
                        scheduler.addCalendar(calendarName, query.schedule().calendar(timeZone), true, false);
                        builder.modifiedByCalendar(calendarName);
                    }
                    var trigger = builder.withSchedule(CronScheduleBuilder.cronSchedule(query.effectiveCron().trim())
                                    .inTimeZone(timeZone).withMisfireHandlingInstructionDoNothing()).build();
                    boolean changed = false;
                    if (existing == null) {
                        scheduler.scheduleJob(newJob(EmailJob.class).withIdentity(key)
                                .usingJobData("queryId", query.id()).build(), trigger);
                        changed = true;
                    } else if (!(existing instanceof CronTrigger cron)
                            || !cron.getCronExpression().equals(trigger.getCronExpression())
                            || !cron.getTimeZone().equals(timeZone)
                            || !query.scheduleKey().equals(java.util.Objects.toString(existing.getJobDataMap().getString("schedule"), ""))) {
                        scheduler.rescheduleJob(triggerKey, trigger);
                        changed = true;
                    }
                    if (query.schedule() == null) scheduler.deleteCalendar(calendarName);
                    if (changed) {
                        var current = scheduler.getTrigger(triggerKey);
                        var schedule = query.schedule() == null ? trigger.getCronExpression()
                                : query.scheduleKey() + " (cron " + trigger.getCronExpression() + ")";
                        log.info("Scheduled query '{}' changed: schedule={} timezone={} nextFireTime={}",
                                query.title(), schedule, timeZone.getID(), current == null ? null : current.getNextFireTime());
                    }
                } catch (SchedulerException exception) {
                    log.error("Could not update schedule for query {} ({})", query.id(), exception.getClass().getSimpleName());
                }
            }
            for (var key : scheduler.getJobKeys(GroupMatcher.jobGroupEquals(GROUP))) {
                if (!desired.contains(key)) {
                    scheduler.deleteJob(key);
                    scheduler.deleteCalendar(GROUP + "-" + key.getName());
                }
            }
        } catch (RuntimeException | SchedulerException exception) {
            log.error("Could not refresh query email schedules ({})", exception.getClass().getSimpleName());
        }
    }

    private static boolean eligible(SavedQuery query) {
        return query.scheduled() && query.permits(Action.EMAIL) && query.parameters().isEmpty()
                && (query.schedule() == null || query.schedule().errors().isEmpty())
                && QuerySchedule.isValidCron(query.effectiveCron())
                && query.emailTo() != null && !query.emailTo().isBlank();
    }

    @Override
    public void stop() {
        try {
            scheduler.shutdown(true);
        } catch (SchedulerException exception) {
            log.error("Could not stop the query email scheduler ({})", exception.getClass().getSimpleName());
        } finally {
            running = false;
        }
    }

    @Override
    public boolean isRunning() { return running; }

    @DisallowConcurrentExecution
    public static class RefreshJob implements Job {
        private final QueryScheduler owner;
        RefreshJob(QueryScheduler owner) { this.owner = owner; }
        @Override
        public void execute(JobExecutionContext context) { owner.refresh(); }
    }

    @DisallowConcurrentExecution
    public static class EmailJob implements Job {
        private final CatalogRepository catalog;
        private final QueryService queries;
        private final EmailService emails;

        EmailJob(CatalogRepository catalog, QueryService queries, EmailService emails) {
            this.catalog = catalog;
            this.queries = queries;
            this.emails = emails;
        }

        @Override
        public void execute(JobExecutionContext context) throws JobExecutionException {
            long id = context.getMergedJobDataMap().getLong("queryId");
            try {
                // Recheck enabled flags, recipients and the current cron on every fire.
                var query = catalog.scheduledQuery(id).orElse(null);
                if (query == null || !eligible(query) || !(context.getTrigger() instanceof CronTrigger trigger)
                        || !query.effectiveCron().trim().equals(trigger.getCronExpression())
                        || !(query.schedule() == null
                            ? trigger.getJobDataMap().getString("schedule") == null || trigger.getJobDataMap().getString("schedule").isEmpty()
                            : query.scheduleKey().equals(trigger.getJobDataMap().getString("schedule")))) return;
                var result = queries.executeScheduled(query);
                long emailId = emails.queue(query, result);
                log.info("Scheduled query {} queued email {}", id, emailId);
            } catch (Exception exception) {
                // Avoid immediate retries, which could duplicate an already committed email.
                log.error("Scheduled query {} failed ({})", id, exception.getClass().getSimpleName());
                throw new JobExecutionException("Scheduled query " + id + " failed", false);
            }
        }
    }
}
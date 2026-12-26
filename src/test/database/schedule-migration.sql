-- Run against a disposable PostgreSQL catalog after migrations through 1.9.0 ONLY.
-- Example: psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/schedule-migration.sql
-- Everything rolls back; identity sequence values may advance. No application jobs run here.
begin;
set local search_path to twenty_twenty;

insert into query_database (title, config_code)
values ('Schedule migration test', 'schedule-migration-test');

insert into saved_query (database_id, title, sql_text, scheduled, enabled, cron_schedule, schedule_options, email_to)
select d.id, 'Schedule migration: ' || f.title, 'select 1', f.scheduled, f.enabled,
  f.cron_schedule, f.schedule_options,
  case when f.title = 'Null cron' then 'schedule-test@example.com' else null end
from query_database d cross join (values
  ('Null cron', true, true, null::text, null::jsonb),
  ('Empty cron', true, true, '', null),
  ('Whitespace cron', true, true, E' \t\n\r ', null),
  ('Disabled query', true, false, null, null),
  ('Legacy cron', true, true, '0 30 9 1 * ?', null),
  ('Structured schedule', true, true, '0 15 10 * * ?',
   '{"dayOfMonth":{"mode":"ALL"},"hour":{"mode":"VALUES","values":[10]},"minute":{"mode":"VALUES","values":[15]},"weekday":{"mode":"VALUES","values":[1]},"month":{"mode":"ALL"}}'::jsonb),
  ('Structured without cron', true, true, null,
   '{"dayOfMonth":{"mode":"LAST_DAY"},"hour":{"mode":"VALUES","values":[9]},"minute":{"mode":"VALUES","values":[30]},"weekday":{"mode":"ALL"},"month":{"mode":"ALL"}}'::jsonb),
  ('Invalid existing options', true, true, null, '{}'::jsonb),
  ('Invalid existing cron', true, true, 'administrator-customized-invalid-cron', null),
  ('Interactive query', false, true, null, null),
  ('Interactive blank cron', false, true, ' ', null),
  ('Interactive existing cron', false, true, '0 0 12 * * ?', null)
) as f(title, scheduled, enabled, cron_schedule, schedule_options)
where d.config_code = 'schedule-migration-test';

create temp table expected_queries on commit drop as select * from saved_query;
create temp table original_databases on commit drop as select * from query_database;
create temp table original_parameters on commit drop as select * from query_parameter;
create temp table original_accounts on commit drop as select * from app_user;
create temp table original_grants on commit drop as select * from query_access;
create temp table original_scope on commit drop as select * from maintainer_database;
create temp table original_history on commit drop as select * from user_status_history;

update expected_queries
set schedule_options = '{"dayOfMonth":{"mode":"ALL"},"hour":{"mode":"VALUES","values":[8]},"minute":{"mode":"VALUES","values":[0]},"weekday":{"mode":"ALL"},"month":{"mode":"ALL"}}'::jsonb,
    cron_schedule = '0 0 8 * * ?'
where scheduled and schedule_options is null
  and (cron_schedule is null or cron_schedule ~ '^[[:space:]]*$');

\ir ../../main/database/main/1.10.0/build.sql

do $$
begin
  if exists ((select * from expected_queries except select * from saved_query)
      union all (select * from saved_query except select * from expected_queries)) then
    raise exception 'Only missing schedules on already scheduled queries must receive daily 08:00 defaults';
  end if;
  if exists (select 1 from saved_query where scheduled and schedule_options is null
      and (cron_schedule is null or cron_schedule ~ '^[[:space:]]*$')) then
    raise exception 'All queries marked as scheduled must have their missing schedule filled';
  end if;
end;
$$;

-- An administrator replacement must survive a rerun, including its weekday restriction.
update saved_query
set schedule_options = '{"dayOfMonth":{"mode":"ALL"},"hour":{"mode":"VALUES","values":[17]},"minute":{"mode":"VALUES","values":[45]},"weekday":{"mode":"VALUES","values":[5]},"month":{"mode":"ALL"}}'::jsonb,
    cron_schedule = '0 45 17 * * ?'
where title = 'Schedule migration: Null cron'
  and database_id = (select id from query_database where config_code = 'schedule-migration-test');
truncate expected_queries;
insert into expected_queries select * from saved_query;

\ir ../../main/database/main/1.10.0/build.sql

do $$
begin
  if exists ((select * from expected_queries except select * from saved_query)
      union all (select * from saved_query except select * from expected_queries)) then
    raise exception 'Rerunning must preserve all schedules and administrator edits';
  end if;
  if exists ((select * from original_databases except select * from query_database)
      union all (select * from query_database except select * from original_databases))
     or exists ((select * from original_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from original_parameters))
     or exists ((select * from original_accounts except select * from app_user)
      union all (select * from app_user except select * from original_accounts))
     or exists ((select * from original_grants except select * from query_access)
      union all (select * from query_access except select * from original_grants))
     or exists ((select * from original_scope except select * from maintainer_database)
      union all (select * from maintainer_database except select * from original_scope))
     or exists ((select * from original_history except select * from user_status_history)
      union all (select * from user_status_history except select * from original_history)) then
    raise exception 'Database settings, parameters, accounts, grants, scope and history must not change';
  end if;
end;
$$;

rollback;
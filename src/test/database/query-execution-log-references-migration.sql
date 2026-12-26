-- Run ONLY against a disposable catalog at 1.14.0, using psql with ON_ERROR_STOP=1.
-- All changes roll back; sequence values may advance. No application jobs run.
begin;
set search_path to twenty_twenty;

create temporary table reference_test_ids (id bigint) on commit drop;
do $$
declare
  database bigint;
  author bigint;
  report bigint;
begin
  insert into query_database(title, config_code) values ('Log reference test', 'log-reference-test')
    returning id into database;
  insert into app_user(username, password_hash, enabled) values ('log-reference-author', 'unused-test-hash', false)
    returning id into author;
  -- A real account with this name must not receive attribution for background jobs.
  insert into app_user(username, password_hash, enabled) values ('scheduler', 'unused-test-hash', false)
    on conflict (username) do nothing;
  insert into saved_query(database_id, title, sql_text, scheduled)
    values (database, 'Log reference report', 'select 1', false) returning id into report;

  with inserted as (
    insert into query_execution_log(query_id, query_title, database_code, action, username,
                                    execution_type, status, started_at, ended_at, error_type) values
      (report, 'Reference test: known', 'log-reference-test', 'CSV', 'log-reference-author',
       'INTERACTIVE', 'SUCCESSFUL', clock_timestamp() - interval '1 minute', clock_timestamp(), null),
      (null, 'Reference test: missing', 'missing-log-reference', 'PREVIEW', 'missing-log-author',
       'INTERACTIVE', 'FAILED', clock_timestamp() - interval '1 minute', clock_timestamp(), 'java.lang.IllegalStateException'),
      (null, 'Reference test: scheduled', 'log-reference-test', 'EMAIL', 'scheduler',
       'SCHEDULED', 'IN_PROGRESS', clock_timestamp(), null, null),
      (null, 'Reference test: scheduler user', 'log-reference-test', 'PREVIEW', 'scheduler',
       'INTERACTIVE', 'IN_PROGRESS', clock_timestamp(), null, null)
    returning id
  ) insert into reference_test_ids select id from inserted;
end;
$$;

create temporary table reference_test_snapshot on commit drop as
select l.id, l.query_id, l.query_title, l.action, l.execution_type, l.status, l.started_at, l.ended_at, l.error_type,
  d.id as expected_database_id, u.id as expected_user_id
from query_execution_log l join reference_test_ids t on t.id = l.id
left join query_database d on d.config_code = l.database_code
left join app_user u on u.username = l.username and l.execution_type = 'INTERACTIVE';

\ir ../../main/database/main/1.15.0/build.sql
\ir foreign-key-indexes.sql

do $$
declare
  execution bigint;
begin
  if (select count(*) from reference_test_snapshot) <> 4
      or exists (select 1 from reference_test_snapshot s left join query_execution_log l on l.id = s.id
        where l.id is null or row(l.query_id, l.query_title, l.action, l.execution_type, l.status,
                                 l.started_at, l.ended_at, l.error_type, l.database_id, l.user_id)
          is distinct from row(s.query_id, s.query_title, s.action, s.execution_type, s.status,
                               s.started_at, s.ended_at, s.error_type, s.expected_database_id, s.expected_user_id)) then
    raise exception 'Backfill changed execution history or assigned incorrect database/user IDs';
  end if;
  if exists (select 1 from information_schema.columns where table_schema = 'twenty_twenty'
      and table_name = 'query_execution_log' and column_name in ('database_code', 'username')) then
    raise exception 'Legacy text references were not removed';
  end if;
  if (select count(*) from pg_constraint where conrelid = 'query_execution_log'::regclass
      and contype = 'f' and confdeltype = 'n'
      and confrelid in ('saved_query'::regclass, 'query_database'::regclass, 'app_user'::regclass)) <> 3 then
    raise exception 'All execution-log foreign keys must preserve history with ON DELETE SET NULL';
  end if;

  select id into execution from reference_test_snapshot where query_title = 'Reference test: known';
  begin
    update query_execution_log set database_id = -1 where id = execution;
    raise exception 'Nonexistent database ID was accepted';
  exception when foreign_key_violation then null;
  end;
  begin
    update query_execution_log set user_id = -1 where id = execution;
    raise exception 'Nonexistent user ID was accepted';
  exception when foreign_key_violation then null;
  end;

  insert into query_execution_log(query_title, database_id, action, user_id, execution_type)
    select 'Reference test: new', expected_database_id, 'PREVIEW', expected_user_id, 'INTERACTIVE'
    from reference_test_snapshot where id = execution;
  insert into query_execution_log(query_title, database_id, action, user_id, execution_type)
    select 'Reference test: new scheduled', expected_database_id, 'EMAIL', null, 'SCHEDULED'
    from reference_test_snapshot where id = execution;

  -- References must survive renaming and a migration rerun, not be remapped by old text.
  update query_database set config_code = 'renamed-log-reference'
    where id = (select expected_database_id from reference_test_snapshot where id = execution);
  update app_user set username = 'renamed-log-author'
    where id = (select expected_user_id from reference_test_snapshot where id = execution);
end;
$$;

\ir ../../main/database/main/1.15.0/build.sql
\ir foreign-key-indexes.sql

do $$
begin
  if exists (select 1 from reference_test_snapshot s left join query_execution_log l on l.id = s.id
      where l.id is null or row(l.database_id, l.user_id, l.status, l.started_at, l.ended_at, l.error_type)
        is distinct from row(s.expected_database_id, s.expected_user_id, s.status, s.started_at, s.ended_at, s.error_type)) then
    raise exception 'Renames or a migration rerun changed stored references or execution state';
  end if;

  delete from saved_query where id in (select query_id from reference_test_snapshot where query_id is not null);
  delete from query_database where config_code = 'renamed-log-reference';
  -- Remove only this disposable fixture account's trigger-created status history to allow its deletion.
  delete from user_status_history where user_id in (select id from app_user where username = 'renamed-log-author');
  delete from app_user where username = 'renamed-log-author';

  if not exists (select 1 from query_execution_log where query_title = 'Reference test: known'
      and query_id is null and database_id is null and user_id is null and status = 'SUCCESSFUL') then
    raise exception 'Deleting referenced records removed history or failed to clear its references';
  end if;
  if not exists (select 1 from query_execution_log where query_title = 'Reference test: new'
      and database_id is null and user_id is null and status = 'IN_PROGRESS' and ended_at is null) then
    raise exception 'New unfinished execution was not preserved after reference deletion';
  end if;
  if (select count(*) from query_execution_log l join reference_test_ids t on t.id = l.id) <> 4 then
    raise exception 'Execution history rows were lost';
  end if;
end;
$$;
rollback;

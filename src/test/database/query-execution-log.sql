-- Run only against a disposable catalog with migrations through 1.13.0 applied.
-- Changes roll back; sequence values may advance. Run using psql with ON_ERROR_STOP=1.
begin;
\ir ../../main/database/main/1.14.0/build.sql

create temporary table execution_log_test_ids (id bigint) on commit drop;

do $$
declare
  execution bigint;
  started timestamptz;
  draft_execution bigint;
begin
  insert into query_execution_log(query_title, database_code, action, username, execution_type)
    values ('Test draft', 'accounting', 'PREVIEW', 'test-author', 'INTERACTIVE')
    returning id, started_at into execution, started;
  insert into execution_log_test_ids values (execution);
  if started is null or not exists(select 1 from query_execution_log
      where id = execution and status = 'IN_PROGRESS' and ended_at is null and error_type is null
        and query_id is null and username = 'test-author' and execution_type = 'INTERACTIVE') then
    raise exception 'New execution must retain its start time, actor, and in-progress status';
  end if;

  insert into query_execution_log(query_title, database_code, action, username, execution_type)
    values ('Background report', 'accounting', 'EMAIL', 'scheduler', 'SCHEDULED')
    returning id into draft_execution;
  update query_execution_log set status = 'SUCCESSFUL', ended_at = greatest(clock_timestamp(), started_at)
    where id = draft_execution;
  if not exists(select 1 from query_execution_log where id = draft_execution
      and status = 'SUCCESSFUL' and ended_at >= started_at and execution_type = 'SCHEDULED') then
    raise exception 'Scheduled success must retain its origin and end timestamp';
  end if;

  insert into query_execution_log(query_title, database_code, action, username, execution_type)
    values ('Failed report', 'accounting', 'CSV', 'test-author', 'INTERACTIVE')
    returning id into draft_execution;
  update query_execution_log set status = 'FAILED', ended_at = greatest(clock_timestamp(), started_at),
    error_type = 'java.lang.IllegalStateException' where id = draft_execution;

  begin
    update query_execution_log set status = 'SUCCESSFUL' where id = execution;
    raise exception 'Completed execution without an end time was accepted';
  exception when check_violation then null;
  end;
  begin
    update query_execution_log set ended_at = clock_timestamp() where id = execution;
    raise exception 'In-progress execution with an end time was accepted';
  exception when check_violation then null;
  end;
  begin
    update query_execution_log set status = 'FAILED', ended_at = clock_timestamp() where id = execution;
    raise exception 'Failed execution without an error type was accepted';
  exception when check_violation then null;
  end;
  begin
    update query_execution_log set status = 'SUCCESSFUL', ended_at = started_at - interval '1 second'
      where id = execution;
    raise exception 'End time before start time was accepted';
  exception when check_violation then null;
  end;
  begin
    update query_execution_log set execution_type = 'UNKNOWN' where id = execution;
    raise exception 'Unknown execution type was accepted';
  exception when check_violation then null;
  end;
  begin
    update query_execution_log set action = 'UNKNOWN' where id = execution;
    raise exception 'Unknown action was accepted';
  exception when check_violation then null;
  end;
end;
$$;

-- A migration rerun must preserve unfinished history, not finalize or delete it.
\ir ../../main/database/main/1.14.0/build.sql
do $$
begin
  if not exists(select 1 from query_execution_log l join execution_log_test_ids t on t.id = l.id
      where l.status = 'IN_PROGRESS' and l.ended_at is null) then
    raise exception 'Unfinished execution history was lost on migration rerun';
  end if;
  if not exists(select 1 from pg_constraint where conrelid = 'query_execution_log'::regclass
      and contype = 'f' and confdeltype = 'n') then
    raise exception 'Query references must use ON DELETE SET NULL to preserve history';
  end if;
end;
$$;
rollback;
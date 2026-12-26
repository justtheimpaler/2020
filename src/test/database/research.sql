-- Run only against a disposable research database after research/1.0.0/build.sql.
-- Example: psql "$TEST_RESEARCH_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/research.sql
-- Test data changes are rolled back; identity sequence values may advance.
begin;
set local search_path to public;

do $$
declare
  sample record;
  actual_count bigint;
  next_id bigint;
begin
  for sample in
    select * from (values
      ('assignees', 120), ('projects', 60), ('goals', 300),
      ('timelines', 600), ('tasks', 3000)
    ) as expected(table_name, row_count)
  loop
    execute format('select count(*) from %I', sample.table_name) into actual_count;
    if actual_count <> sample.row_count then
      raise exception 'Expected % rows in %, found %', sample.row_count, sample.table_name, actual_count;
    end if;
    select nextval(pg_get_serial_sequence(sample.table_name, 'id')) into next_id;
    if next_id <= sample.row_count then
      raise exception 'Identity sequence for % would collide with seed IDs', sample.table_name;
    end if;
  end loop;

  if exists (
    select 1 from goals g join projects p on p.id = g.project_id
    where g.starts_on < p.starts_on or g.due_on > p.ends_on
  ) then raise exception 'Seed goal dates must fit inside their project'; end if;

  if exists (
    select 1 from timelines tl join goals g on g.id = tl.goal_id
    where tl.starts_on < g.starts_on or tl.ends_on > g.due_on
  ) then raise exception 'Seed timeline dates must fit inside their goal'; end if;

  if exists (
    select 1 from tasks t join timelines tl on tl.id = t.timeline_id
    where t.goal_id <> tl.goal_id or t.starts_on < tl.starts_on or t.due_on > tl.ends_on
  ) then raise exception 'Seed tasks must belong to and fit inside their timeline'; end if;

  if exists (
    select 1 from assignees a where not exists (select 1 from tasks t where t.assignee_id = a.id)
  ) then raise exception 'Every sample assignee must have tasks'; end if;

  if exists (
    select 1 from projects p where (select count(*) from goals g where g.project_id = p.id) <> 5
  ) then raise exception 'Every sample project must have five goals'; end if;

  if exists (
    select 1 from goals g where (select count(*) from timelines tl where tl.goal_id = g.id) <> 2
  ) then raise exception 'Every sample goal must have two timeline phases'; end if;

  if exists (
    select 1 from timelines tl where (select count(*) from tasks t where t.timeline_id = tl.id) <> 5
  ) then raise exception 'Every sample timeline phase must have five tasks'; end if;

  begin
    update tasks set timeline_id = 3 where id = 1;
    raise exception 'A task must not reference another goal''s timeline';
  exception when foreign_key_violation then null;
  end;

  begin
    update tasks set assignee_id = -1 where id = 1;
    raise exception 'Tasks must reject nonexistent assignees';
  exception when foreign_key_violation then null;
  end;

  begin
    delete from projects where id = 1;
    raise exception 'Deleting a project must not orphan its goals';
  exception when foreign_key_violation then null;
  end;

  begin
    update projects set ends_on = starts_on - 1 where id = 1;
    raise exception 'Projects must reject reversed date ranges';
  exception when check_violation then null;
  end;

  begin
    update tasks set due_on = starts_on - 1 where id = 1;
    raise exception 'Tasks must reject reversed date ranges';
  exception when check_violation then null;
  end;

  begin
    update tasks set status = 'UNKNOWN' where id = 1;
    raise exception 'Tasks must reject invalid statuses';
  exception when check_violation then null;
  end;

  begin
    update tasks set status = 'COMPLETED', progress_percent = 99 where id = 1;
    raise exception 'Completed tasks must have 100 percent progress';
  exception when check_violation then null;
  end;

  begin
    update tasks set progress_percent = 101 where id = 1;
    raise exception 'Task progress must stay between zero and 100';
  exception when check_violation then null;
  end;
end;
$$;

select 'assignees' as table_name, count(*) as row_count from assignees
union all select 'projects', count(*) from projects
union all select 'goals', count(*) from goals
union all select 'timelines', count(*) from timelines
union all select 'tasks', count(*) from tasks;

rollback;

-- Run against a disposable catalog after migrations through 1.8.0 ONLY.
-- Example: psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/report-library.sql
-- The migration and all test data roll back; sequence values may advance.
begin;
set local search_path to twenty_twenty;

insert into app_user (username, password_hash, maintainer)
values ('report-migration-test', 'test-only-not-a-real-password', true);
insert into query_access (user_id, query_id)
select u.id, q.id from app_user u cross join saved_query q where u.username = 'report-migration-test';
insert into maintainer_database (user_id, database_id)
select u.id, d.id from app_user u cross join query_database d where u.username = 'report-migration-test';

create temp table original_databases on commit drop as select * from query_database;
create temp table original_queries on commit drop as select * from saved_query;
create temp table original_parameters on commit drop as select * from query_parameter;
create temp table original_accounts on commit drop as select * from app_user;
create temp table original_grants on commit drop as select * from query_access;
create temp table original_scope on commit drop as select * from maintainer_database;
create temp table original_history on commit drop as select * from user_status_history;
create temp table expected_reports (config_code text, title text, parameter_count int) on commit drop;
insert into expected_reports values
  ('rd', 'Research project progress', 1),
  ('rd', 'Research goal timelines', 1),
  ('rd', 'Research task backlog', 2),
  ('rd', 'Research assignee workload', 0),
  ('baking', 'Bakery operating summary', 0),
  ('baking', 'Baker order workload', 1),
  ('baking', 'Baking product catalog', 1),
  ('baking', 'Baking orders by date', 4),
  ('baking', 'Baking order details', 1),
  ('baking', 'Baking product sales', 1),
  ('baking', 'Baking daily revenue', 2);

\ir ../../main/database/main/1.9.0/build.sql

do $$
begin
  if exists (
    select 1 from expected_reports e
    where (select count(*) from saved_query q join query_database d on d.id = q.database_id
           where d.config_code = e.config_code and q.title = e.title) <> 1
  ) then raise exception 'Every new report must exist exactly once in its correct database'; end if;

  if exists (
    select 1 from expected_reports e
    join query_database d on d.config_code = e.config_code
    join saved_query q on q.database_id = d.id and q.title = e.title
    where q.scheduled or q.cron_schedule is not null or q.schedule_options is not null
       or q.email_to is not null or q.sql_text !~* '^[[:space:]]*(select|with)[[:space:]]'
       or (select count(*) from query_parameter p where p.query_id = q.id) <> e.parameter_count
  ) then raise exception 'Reports must be read-only, unscheduled and have the expected parameters'; end if;

  if exists (select * from original_databases except select * from query_database)
     or exists (select * from original_queries except select * from saved_query)
     or exists (select * from original_parameters except select * from query_parameter) then
    raise exception 'Existing database settings, SQL and parameters must be preserved';
  end if;
end;
$$;

-- Keep an administrator edit to both report metadata and a parameter on rerun.
update saved_query set description = 'Administrator-customized research report'
where title = 'Research project progress'
  and database_id = (select id from query_database where config_code = 'rd');
update query_parameter set label = 'Administrator-customized project status'
where name = 'project_status' and query_id = (
  select q.id from saved_query q join query_database d on d.id = q.database_id
  where d.config_code = 'rd' and q.title = 'Research project progress'
);
create temp table installed_databases on commit drop as select * from query_database;
create temp table installed_queries on commit drop as select * from saved_query;
create temp table installed_parameters on commit drop as select * from query_parameter;

\ir ../../main/database/main/1.9.0/build.sql

do $$
begin
  if exists ((select * from installed_databases except select * from query_database)
      union all (select * from query_database except select * from installed_databases))
     or exists ((select * from installed_queries except select * from saved_query)
      union all (select * from saved_query except select * from installed_queries))
     or exists ((select * from installed_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from installed_parameters)) then
    raise exception 'Rerunning must not duplicate reports or overwrite administrator edits';
  end if;

  if exists ((select * from original_accounts except select * from app_user)
      union all (select * from app_user except select * from original_accounts))
     or exists ((select * from original_grants except select * from query_access)
      union all (select * from query_access except select * from original_grants))
     or exists ((select * from original_scope except select * from maintainer_database)
      union all (select * from maintainer_database except select * from original_scope))
     or exists ((select * from original_history except select * from user_status_history)
      union all (select * from user_status_history except select * from original_history)) then
    raise exception 'Accounts, execution grants, maintainer scope and audit history must not change';
  end if;
end;
$$;

select d.config_code, count(*) as reports
from expected_reports e join query_database d on d.config_code = e.config_code
join saved_query q on q.database_id = d.id and q.title = e.title
group by d.config_code order by d.config_code;

rollback;

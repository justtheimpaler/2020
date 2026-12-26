-- Run only against a disposable catalog initialized through 1.10.0.
-- psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/parameter-types-migration.sql
begin;
set local search_path to twenty_twenty;
create temp table original_parameters on commit drop as select * from query_parameter;

\ir ../../main/database/main/1.11.0/build.sql

do $$
begin
  if exists ((select * from original_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from original_parameters)) then
    raise exception 'Parameter migration must preserve existing parameter data';
  end if;
end;
$$;

insert into query_database(title, config_code) values ('Parameter types test', 'parameter-types-test');
insert into saved_query(database_id, title, sql_text, scheduled)
select id, 'Parameter types test', 'select 1', false from query_database where config_code = 'parameter-types-test';

insert into query_parameter(query_id, query_scheduled, position, name, label, type)
select q.id, false, t.position, 'filter_' || t.position, t.type, t.type
from saved_query q join query_database d on d.id = q.database_id
cross join unnest(array['DATE_RANGE', 'DATE_TIME_RANGE', 'YEAR', 'YEAR_MONTH', 'YEAR_RANGE',
  'YEAR_MONTH_RANGE', 'SET_OF_WEEKDAYS', 'HOUR', 'HOUR_RANGE']) with ordinality as t(type, position)
where d.config_code = 'parameter-types-test';

-- Rerunning must preserve new definitions as well as legacy ones.
create temp table expected_parameters on commit drop as select * from query_parameter;
\ir ../../main/database/main/1.11.0/build.sql

do $$
begin
  if exists ((select * from expected_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from expected_parameters)) then
    raise exception 'Rerunning must preserve all parameter definitions';
  end if;
  begin
    update query_parameter set type = 'UNSUPPORTED'
    where query_id = (select q.id from saved_query q join query_database d on d.id = q.database_id
      where d.config_code = 'parameter-types-test');
    raise exception 'Unsupported parameter types must be rejected';
  exception when check_violation then null;
  end;
end;
$$;
rollback;
-- Run only against a disposable catalog initialized through 1.19.0.
-- psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/multi-select-parameter-migration.sql
begin;
set local search_path to twenty_twenty;
create temp table original_parameters on commit drop as select * from query_parameter;

\ir ../../main/database/main/1.20.0/build.sql

do $$
begin
  if exists ((select * from original_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from original_parameters)) then
    raise exception 'Multi-select migration must preserve existing parameter data';
  end if;
end;
$$;

insert into query_database(title, config_code) values ('Multi-select migration test', 'multi-select-migration-test');
insert into saved_query(database_id, title, sql_text, scheduled)
select id, 'Multi-select migration test', 'select 1', false from query_database where config_code = 'multi-select-migration-test';

insert into query_parameter(query_id, query_scheduled, position, name, label, type, option_values)
select q.id, false, t.position, 'filter_' || t.position, t.type, t.type, t.option_values
from saved_query q join query_database d on d.id = q.database_id
cross join (values
  (1, 'STRING_SELECT_MANY', 'Open,Closed'),
  (2, 'NUMERIC_SELECT_MANY', '1,2.5,10')
) as t(position, type, option_values)
where d.config_code = 'multi-select-migration-test';

create temp table expected_parameters on commit drop as select * from query_parameter;
\ir ../../main/database/main/1.20.0/build.sql

do $$
begin
  if exists ((select * from expected_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from expected_parameters)) then
    raise exception 'Rerunning multi-select migration must preserve all parameter definitions';
  end if;
  begin
    update query_parameter set type = 'UNSUPPORTED'
    where name = 'filter_1' and query_id = (select q.id from saved_query q join query_database d on d.id = q.database_id
      where d.config_code = 'multi-select-migration-test');
    raise exception 'Unsupported parameter types must be rejected';
  exception when check_violation then null;
  end;
  begin
    update query_parameter set option_values = null
    where name = 'filter_1' and query_id = (select q.id from saved_query q join query_database d on d.id = q.database_id
      where d.config_code = 'multi-select-migration-test');
    raise exception 'Multi-select definitions must require choice values';
  exception when check_violation then null;
  end;
end;
$$;
rollback;

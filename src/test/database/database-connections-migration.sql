\set ON_ERROR_STOP on
-- Run only against a disposable catalog at 1.15.0. All changes roll back.
begin;
set search_path to twenty_twenty;

insert into query_database(title, config_code, enabled) values
  ('Migration active', 'migration-active', true),
  ('Migration disabled', 'migration-disabled', false);

create temporary table database_metadata_before as
  select id, to_jsonb(d) - 'enabled' as metadata from query_database d;
create temporary view protected_catalog as select jsonb_build_object(
  'queries', (select jsonb_agg(to_jsonb(q) order by id) from saved_query q),
  'parameters', (select jsonb_agg(to_jsonb(p) order by id) from query_parameter p),
  'users', (select jsonb_agg(to_jsonb(u) order by id) from app_user u),
  'access', (select jsonb_agg(to_jsonb(a) order by user_id, query_id) from query_access a),
  'maintainers', (select jsonb_agg(to_jsonb(m) order by user_id, database_id) from maintainer_database m)
) as data;
create temporary table protected_before as select * from protected_catalog;

\ir ../../main/database/main/1.16.0/build.sql

do $$
begin
  if exists (select 1 from query_database where enabled) then
    raise exception 'Unconfigured legacy connections must be disabled';
  end if;
  if exists (select 1 from query_database where url <> '' or username <> '' or password <> ''
      or driver_location <> 'classpath:org.postgresql.Driver') then
    raise exception 'Migration must not invent environment-specific credentials';
  end if;
  if exists (select 1 from database_metadata_before b full join query_database d on d.id = b.id
      where b.metadata is distinct from to_jsonb(d) - array['enabled', 'url', 'username', 'password', 'driver_location']) then
    raise exception 'Database metadata changed';
  end if;
  if (select data from protected_before) is distinct from (select data from protected_catalog) then
    raise exception 'Queries, parameters, accounts, or assignments changed';
  end if;
  begin
    update query_database set enabled = true where config_code = 'migration-active';
    raise exception 'Unconfigured activation was accepted';
  exception when check_violation then null;
  end;
end;
$$;

update query_database set url = 'jdbc:postgresql://localhost/one', username = 'reader',
  password = ' secret with spaces ', driver_location = '/opt/drivers/postgresql.jar', enabled = true
where config_code = 'migration-active';
update query_database set url = 'jdbc:postgresql://localhost/two', username = 'another-reader',
  password = '', enabled = false where config_code = 'migration-disabled';
create temporary table configured_before as select id, to_jsonb(d) as data from query_database d;

\ir ../../main/database/main/1.16.0/build.sql

do $$
begin
  if exists (select 1 from configured_before b full join query_database d on d.id = b.id
      where b.data is distinct from to_jsonb(d)) then
    raise exception 'Rerun changed connection details or enabled status';
  end if;
  if (select data from protected_before) is distinct from (select data from protected_catalog) then
    raise exception 'Rerun changed protected catalog data';
  end if;
end;
$$;
rollback;
\set ON_ERROR_STOP on
-- Run only against a disposable catalog at 1.16.0. All changes roll back.
begin;
set search_path to twenty_twenty;

insert into query_database(title, config_code, url, username, password, driver_location, enabled) values
  ('Legacy PostgreSQL', 'test-lib-postgres', 'jdbc:postgresql://localhost/one', 'reader', ' secret ', 'classpath:org.postgresql.Driver', true),
  ('Legacy absolute', 'test-lib-absolute', 'jdbc:postgresql://localhost/two', 'reader', ' secret ', '/opt/drivers/postgresql.jar', true),
  ('Nested local', 'test-lib-nested', 'jdbc:postgresql://localhost/three', 'reader', ' secret ', 'postgres/postgresql.jar', true);

create temporary table database_before as
  select id, to_jsonb(d) - array['driver_location', 'enabled'] as data from query_database d;
create temporary view protected_catalog as select jsonb_build_object(
  'queries', (select jsonb_agg(to_jsonb(q) order by id) from saved_query q),
  'parameters', (select jsonb_agg(to_jsonb(p) order by id) from query_parameter p),
  'users', (select jsonb_agg(to_jsonb(u) order by id) from app_user u),
  'access', (select jsonb_agg(to_jsonb(a) order by user_id, query_id) from query_access a),
  'maintainers', (select jsonb_agg(to_jsonb(m) order by user_id, database_id) from maintainer_database m)
) as data;
create temporary table protected_before as select * from protected_catalog;

\ir ../../main/database/main/1.17.0/build.sql

do $$
declare invalid text;
begin
  if not exists (select 1 from query_database where config_code = 'test-lib-postgres'
      and driver_location = 'postgresql-42.7.15.jar' and enabled) then
    raise exception 'Legacy PostgreSQL default was not converted';
  end if;
  if not exists (select 1 from query_database where config_code = 'test-lib-absolute'
      and driver_location = '' and not enabled) then
    raise exception 'Unsafe legacy location was not disabled and cleared';
  end if;
  if not exists (select 1 from query_database where config_code = 'test-lib-nested'
      and driver_location = 'postgres/postgresql.jar' and enabled) then
    raise exception 'Valid relative location was changed';
  end if;
  foreach invalid in array array['/tmp/driver.jar', '../driver.jar', 'vendor/../../driver.jar',
      './driver.jar', 'vendor/./driver.jar', 'vendor//driver.jar', 'classpath:org.postgresql.Driver',
      'https://example.com/driver.jar', 'C:/driver.jar', 'driver.jar#fragment', 'driver.jar?query',
      'vendor' || chr(92) || 'driver.jar'] loop
    begin
      update query_database set enabled = false, driver_location = invalid where config_code = 'test-lib-nested';
      raise exception 'Invalid driver location accepted: %', invalid;
    exception when check_violation then null;
    end;
  end loop;
  if exists (select 1 from database_before b full join query_database d on d.id = b.id
      where b.data is distinct from to_jsonb(d) - array['driver_location', 'enabled']) then
    raise exception 'Database metadata or credentials changed';
  end if;
  if (select data from protected_before) is distinct from (select data from protected_catalog) then
    raise exception 'Queries, parameters, accounts, or assignments changed';
  end if;
end;
$$;

create temporary table migrated_before as select id, to_jsonb(d) as data from query_database d;
\ir ../../main/database/main/1.17.0/build.sql
do $$
begin
  if exists (select 1 from migrated_before b full join query_database d on d.id = b.id
      where b.data is distinct from to_jsonb(d)) then
    raise exception 'Rerun changed connection details or status';
  end if;
end;
$$;
rollback;
\set ON_ERROR_STOP on
-- Run only against a disposable catalog at 1.17.0. All changes roll back.
begin;
set search_path to twenty_twenty;

insert into query_database(title, config_code, url, username, password, driver_location, enabled) values
  ('Driver PostgreSQL', 'test-class-postgres', 'jdbc:postgresql://localhost/one', 'reader', ' secret ', 'postgres.jar', true),
  ('Driver MySQL', 'test-class-mysql', 'jdbc:mysql://localhost/two', 'reader', ' secret ', 'mysql.jar', true),
  ('Driver unknown', 'test-class-other', 'jdbc:other://localhost/three', 'reader', ' secret ', 'other.jar', true),
  ('Driver disabled', 'test-class-disabled', 'jdbc:mysql://localhost/four', 'reader', '', 'mysql.jar', false);

create temporary table database_before as
  select id, to_jsonb(d) - 'enabled' as data from query_database d;
create temporary view protected_catalog as select jsonb_build_object(
  'queries', (select jsonb_agg(to_jsonb(q) order by id) from saved_query q),
  'parameters', (select jsonb_agg(to_jsonb(p) order by id) from query_parameter p),
  'users', (select jsonb_agg(to_jsonb(u) order by id) from app_user u),
  'access', (select jsonb_agg(to_jsonb(a) order by user_id, query_id) from query_access a),
  'maintainers', (select jsonb_agg(to_jsonb(m) order by user_id, database_id) from maintainer_database m)
) as data;
create temporary table protected_before as select * from protected_catalog;

\ir ../../main/database/main/1.18.0/build.sql

do $$
declare invalid text;
begin
  if not exists (select 1 from query_database where config_code = 'test-class-postgres'
      and driver_class = 'org.postgresql.Driver' and enabled) then
    raise exception 'PostgreSQL class was not backfilled';
  end if;
  if not exists (select 1 from query_database where config_code = 'test-class-mysql'
      and driver_class = 'com.mysql.cj.jdbc.Driver' and enabled) then
    raise exception 'MySQL class was not backfilled';
  end if;
  if not exists (select 1 from query_database where config_code = 'test-class-other'
      and driver_class = '' and not enabled) then
    raise exception 'Unknown driver must require explicit configuration';
  end if;
  if not exists (select 1 from query_database where config_code = 'test-class-disabled'
      and driver_class = 'com.mysql.cj.jdbc.Driver' and not enabled) then
    raise exception 'Disabled MySQL registration status changed';
  end if;
  foreach invalid in array array['', '1Driver', 'org..Driver', 'org/postgresql/Driver', 'org.Driver()'] loop
    begin
      update query_database set driver_class = invalid where config_code = 'test-class-mysql';
      raise exception 'Invalid active driver class was accepted: %', invalid;
    exception when check_violation then null;
    end;
  end loop;
  if exists (select 1 from database_before b full join query_database d on d.id = b.id
      where b.data is distinct from to_jsonb(d) - array['enabled', 'driver_class']) then
    raise exception 'Connection metadata or credentials changed';
  end if;
  if (select data from protected_before) is distinct from (select data from protected_catalog) then
    raise exception 'Queries, parameters, accounts, or assignments changed';
  end if;
end;
$$;

update query_database set driver_class = 'example.CustomDriver' where config_code = 'test-class-postgres';
create temporary table migrated_before as select id, to_jsonb(d) as data from query_database d;
\ir ../../main/database/main/1.18.0/build.sql
do $$
begin
  if exists (select 1 from migrated_before b full join query_database d on d.id = b.id
      where b.data is distinct from to_jsonb(d)) then
    raise exception 'Rerun changed connection details, status, or explicit class edits';
  end if;
end;
$$;
rollback;
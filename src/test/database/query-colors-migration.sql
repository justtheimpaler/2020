-- Run only against a disposable catalog initialized through 1.11.0.
-- psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/query-colors-migration.sql
begin;
set local search_path to twenty_twenty;

insert into query_database(title, config_code) values
  ('Query colors migration A', 'query-color-migration-a'),
  ('Query colors migration B', 'query-color-migration-b');
insert into saved_query(database_id, title, sql_text, scheduled)
select d.id, 'Color test ' || n, 'select 1', false
from query_database d cross join generate_series(1, 45) n
where d.config_code = 'query-color-migration-a';
insert into saved_query(database_id, title, sql_text, scheduled)
select d.id, 'Color test ' || n, 'select 1', false
from query_database d cross join generate_series(1, 3) n
where d.config_code = 'query-color-migration-b';

create temp table original_queries on commit drop as select id, to_jsonb(q) as definition from saved_query q;
create temp table original_parameters on commit drop as select * from query_parameter;
create temp table original_grants on commit drop as select * from query_access;

\ir ../../main/database/main/1.12.0/build.sql

do $$
begin
  if exists (select 1 from original_queries o full join saved_query q on q.id = o.id
      where o.id is null or q.id is null or to_jsonb(q) - 'query_color' <> o.definition) then
    raise exception 'Color migration must preserve every existing query definition';
  end if;
  if exists (select database_id from saved_query group by database_id
      having count(distinct query_color) <> least(count(*), 40)) then
    raise exception 'Existing queries must receive distinct colors until the palette is exhausted';
  end if;
  if exists ((select * from original_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from original_parameters)) then
    raise exception 'Color migration must preserve parameter definitions';
  end if;
  if exists ((select * from original_grants except select * from query_access)
      union all (select * from query_access except select * from original_grants)) then
    raise exception 'Color migration must preserve query grants';
  end if;
end;
$$;

-- A maintainer's later color choice must survive a migration rerun.
update saved_query set query_color = '#475569' where id = (select min(id) from saved_query);
create temp table expected_colors on commit drop as select id, query_color from saved_query;
\ir ../../main/database/main/1.12.0/build.sql

do $$
begin
  if exists (select 1 from expected_colors e join saved_query q using (id) where e.query_color <> q.query_color) then
    raise exception 'Rerunning must preserve assigned and manually edited colors';
  end if;
  begin
    update saved_query set query_color = '#ffffff' where id = (select min(id) from saved_query);
    raise exception 'Colors outside the palette must be rejected';
  exception when check_violation then null;
  end;
  begin
    update saved_query set query_color = null where id = (select min(id) from saved_query);
    raise exception 'Null colors must be rejected';
  exception when not_null_violation then null;
  end;
end;
$$;

insert into saved_query(database_id, title, sql_text, scheduled)
select id, 'Default query color', 'select 1', false from query_database where config_code = 'query-color-migration-b';
do $$
begin
  if (select query_color from saved_query where title = 'Default query color') <> '#315fe5' then
    raise exception 'Direct inserts must receive the default palette color';
  end if;
end;
$$;
rollback;

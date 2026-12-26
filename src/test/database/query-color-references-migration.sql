-- Run only against a disposable catalog initialized through 1.12.0.
-- psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/query-color-references-migration.sql
begin;
set local search_path to twenty_twenty;

-- Exercise an existing palette, including an exact match with different hex case.
create table if not exists color(id integer primary key, rbg varchar(7) not null);
insert into color(id, rbg)
select coalesce(max(id), 0) + 1, upper((select query_color from saved_query order by id limit 1)) from color;
insert into color(id, rbg) select max(id) + 1, '#abcdef' from color;
create temp table original_palette on commit drop as select * from color;
create temp table original_queries on commit drop as select id, to_jsonb(q) as definition from saved_query q;
create temp table original_parameters on commit drop as select * from query_parameter;
create temp table original_grants on commit drop as select * from query_access;

\ir ../../main/database/main/1.13.0/build.sql

do $$
begin
  if exists (select 1 from original_queries o full join saved_query q using (id)
      where o.id is null or q.id is null or to_jsonb(q) - 'color_id' <> o.definition - 'query_color') then
    raise exception 'Color-reference migration must preserve query definitions';
  end if;
  if exists (select 1 from original_queries o join saved_query q using (id)
      join color c on c.id = q.color_id where lower(c.rbg) <> lower(o.definition ->> 'query_color')) then
    raise exception 'Legacy hex colors must be preserved through the color reference';
  end if;
  if exists (select 1 from original_palette p left join color c using (id) where c.id is null or c.rbg <> p.rbg) then
    raise exception 'Existing palette IDs and values must not change';
  end if;
  if exists (select 1 from original_queries o join saved_query q using (id)
      where exists (select 1 from original_palette p where lower(p.rbg) = lower(o.definition ->> 'query_color'))
        and q.color_id <> (select min(p.id) from original_palette p where lower(p.rbg) = lower(o.definition ->> 'query_color'))) then
    raise exception 'Existing matching colors must be reused, ignoring hex case';
  end if;
  if exists ((select * from original_parameters except select * from query_parameter)
      union all (select * from query_parameter except select * from original_parameters))
      or exists ((select * from original_grants except select * from query_access)
      union all (select * from query_access except select * from original_grants)) then
    raise exception 'Parameters and grants must be preserved';
  end if;
  if exists (select 1 from information_schema.columns where table_schema = 'twenty_twenty'
      and table_name = 'saved_query' and column_name = 'query_color') then
    raise exception 'The legacy query_color column must be removed';
  end if;
  begin
    update saved_query set color_id = (select max(id) + 1 from color) where id = (select min(id) from saved_query);
    raise exception 'Unknown color IDs must be rejected';
  exception when foreign_key_violation then null;
  end;
  begin
    update saved_query set color_id = null where id = (select min(id) from saved_query);
    raise exception 'Null color IDs must be rejected';
  exception when not_null_violation then null;
  end;
  begin
    delete from color where id = (select color_id from saved_query order by id limit 1);
    raise exception 'Referenced colors must not be deleted';
  exception when foreign_key_violation then null;
  end;
  begin
    update color set rbg = '#xyzxyz' where id = (select min(id) from color);
    raise exception 'Invalid hexadecimal RGB values must be rejected';
  exception when check_violation then null;
  end;
end;
$$;

-- Preserve later administrator choices and palette edits on rerun.
update saved_query set color_id = (select id from color where rbg = '#abcdef') where id = (select min(id) from saved_query);
update color set rbg = '#ABC123' where rbg = '#abcdef';
create temp table expected_queries on commit drop as select * from saved_query;
create temp table expected_palette on commit drop as select * from color;
\ir ../../main/database/main/1.13.0/build.sql
do $$
begin
  if exists ((select * from expected_queries except select * from saved_query)
      union all (select * from saved_query except select * from expected_queries))
      or exists ((select * from expected_palette except select * from color)
      union all (select * from color except select * from expected_palette)) then
    raise exception 'Rerunning must preserve query references and palette edits';
  end if;
end;
$$;

insert into saved_query(database_id, title, sql_text, scheduled)
select id, 'Default referenced color', 'select 1', false from query_database order by id limit 1;
do $$
begin
  if (select color_id from saved_query where title = 'Default referenced color') <> (select min(id) from color) then
    raise exception 'Direct inserts must receive a valid default color ID';
  end if;
end;
$$;
rollback;

-- Catalogs initialized before color existed must also upgrade successfully.
begin;
set local search_path to twenty_twenty;
drop table if exists color;
\ir ../../main/database/main/1.13.0/build.sql
do $$
begin
  if (select count(*) from color where id between 1 and 40) <> 40 then
    raise exception 'A missing color table must receive the 40 seeded colors';
  end if;
  if exists (select 1 from saved_query q left join color c on c.id = q.color_id where c.id is null) then
    raise exception 'Every query must reference an existing color';
  end if;
end;
$$;
rollback;
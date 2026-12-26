-- Run against a disposable PostgreSQL catalog after migrations through 1.7.0 only.
-- Example: psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/maintainer-migration.sql
-- Everything, including the migration itself, is rolled back.
begin;
set local search_path to twenty_twenty;

insert into app_user(username, password_hash, manager, admin, enabled) values
  ('rename-test-maintainer', 'test-only-password', true, false, true),
  ('rename-test-disabled', 'test-only-password', true, false, false),
  ('rename-test-admin', 'test-only-password', false, true, true),
  ('rename-test-user', 'test-only-password', false, false, true);
insert into manager_database(user_id, database_id)
select u.id, d.id from app_user u cross join query_database d
where u.username in ('rename-test-maintainer', 'rename-test-disabled');
insert into query_access(user_id, query_id)
select u.id, q.id from app_user u cross join saved_query q where u.username like 'rename-test-%';

create temp table expected_accounts on commit drop as
select *, manager as expected_maintainer, security_version + case when manager or admin then 1 else 0 end as expected_version
from app_user where username like 'rename-test-%';
create temp table expected_scope on commit drop as select * from manager_database;
create temp table expected_grants on commit drop as select * from query_access;
create temp table expected_history on commit drop as select * from user_status_history;

\ir ../../main/database/main/1.8.0/build.sql
\ir ../../main/database/main/1.8.0/build.sql

do $$
begin
  if to_regclass('twenty_twenty.manager_database') is not null or exists (
      select 1 from information_schema.columns where table_schema = 'twenty_twenty'
        and table_name = 'app_user' and column_name = 'manager') then
    raise exception 'Legacy role schema names must be removed';
  end if;
  if exists (
      select 1 from expected_accounts e left join app_user u on u.id = e.id
      where u.id is null or row(u.username, u.password_hash, u.enabled, u.admin, u.maintainer, u.security_version)
        is distinct from row(e.username, e.password_hash, e.enabled, e.admin, e.expected_maintainer, e.expected_version)) then
    raise exception 'Role rename must preserve accounts and invalidate affected sessions exactly once';
  end if;
  if exists ((select * from expected_scope except select * from maintainer_database)
      union all (select * from maintainer_database except select * from expected_scope)) then
    raise exception 'Database assignments must be preserved';
  end if;
  if exists ((select * from expected_grants except select * from query_access)
      union all (select * from query_access except select * from expected_grants)) then
    raise exception 'Report execution grants must be preserved';
  end if;
  if exists ((select * from expected_history except select * from user_status_history)
      union all (select * from user_status_history except select * from expected_history)) then
    raise exception 'Role rename must not alter status history';
  end if;

  update app_user set maintainer = false where username = 'rename-test-maintainer';
  if (select u.security_version <> e.expected_version + 1
      from app_user u join expected_accounts e on u.id = e.id where u.username = 'rename-test-maintainer') then
    raise exception 'Maintainer role changes must still invalidate sessions';
  end if;
end;
$$;

rollback;
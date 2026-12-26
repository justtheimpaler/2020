-- Run against a disposable PostgreSQL catalog after migrations through 1.8.0.
-- Example: psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/user-management.sql
-- All test account/data changes are rolled back; identity sequence values may advance.
begin;
set local search_path to twenty_twenty;
select set_config('app.changed_by', 'audit-test-admin', true);

do $$
declare
  test_id bigint;
  event_count integer;
  version_before bigint;
  current_version bigint;
  periods integer;
begin
  insert into app_user(username, password_hash) values ('audit-regression-user', 'test-only-not-a-real-password')
    returning id into test_id;

  select count(*) into event_count from user_status_history
    where user_id = test_id and enabled and source = 'CREATED' and changed_by = 'audit-test-admin';
  if event_count <> 1 then raise exception 'Creation must record the initial enabled state and actor'; end if;

  select security_version into version_before from app_user where id = test_id;
  update app_user set enabled = false where id = test_id;
  select security_version into current_version from app_user where id = test_id;
  if current_version <> version_before + 1 then raise exception 'Disabling must invalidate sessions'; end if;

  update app_user set enabled = false where id = test_id;
  select count(*) into event_count from user_status_history where user_id = test_id;
  if event_count <> 2 then raise exception 'Repeated status must not add an audit event'; end if;
  select security_version into current_version from app_user where id = test_id;
  if current_version <> version_before + 1 then raise exception 'No-op updates must not change the version'; end if;

  update app_user set enabled = true where id = test_id;
  select count(*) into event_count from user_status_history where user_id = test_id;
  if event_count <> 3 then raise exception 'Re-enabling must add one audit event'; end if;

  -- The same interval query as the API: closed active, closed inactive, current active.
  select count(*) into periods from (
    select enabled, lead(changed_at) over (order by id) as until
    from user_status_history where user_id = test_id
  ) h where until is not null;
  if periods <> 2 then raise exception 'History must have exactly two closed intervals'; end if;
  select count(*) into periods from (
    select enabled, lead(changed_at) over (order by id) as until
    from user_status_history where user_id = test_id
  ) h where until is null and enabled;
  if periods <> 1 then raise exception 'The current interval must be active and open-ended'; end if;

  -- A failed transaction/savepoint must preserve both state and audit consistency.
  begin
    update app_user set enabled = false where id = test_id;
    raise exception using errcode = 'P0002', message = 'Intentional rollback';
  exception when no_data_found then
    null;
  end;
  select count(*) into event_count from user_status_history where user_id = test_id;
  if event_count <> 3 or not (select enabled from app_user where id = test_id) then
    raise exception 'Rolled-back status changes must not leave audit events';
  end if;

  select security_version into version_before from app_user where id = test_id;
  update app_user set username = 'audit-regression-renamed' where id = test_id;
  update app_user set password_hash = 'another-test-only-password' where id = test_id;
  update app_user set maintainer = true where id = test_id;
  update app_user set maintainer = false, admin = true where id = test_id;
  select security_version into current_version from app_user where id = test_id;
  if current_version <> version_before + 4 then raise exception 'Credential and role changes must invalidate sessions'; end if;
  select count(*) into event_count from user_status_history where user_id = test_id;
  if event_count <> 3 then raise exception 'Non-status edits must not invent status transitions'; end if;
end;
$$;

rollback;
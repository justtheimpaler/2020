-- Destructive: development databases only.
set search_path to public;

drop table query_execution_log;
drop table parameter;
drop table parameter_type;
drop table access;
drop table "query";

drop table "database";
drop table jdbc_driver;

drop table "grant";
drop table role;

alter table profile drop column team_id;
drop table team;

drop table user_status_history;
drop table profile;
drop table "user";

drop table property;
drop table color;

--drop function track_user_security();
--drop function track_user_status();
drop function if exists prevent_access_history_update();
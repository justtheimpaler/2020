-- Destructive: development databases only.
set search_path to public;

drop table query_execution_log;

drop table user_status_history;

drop table query_parameter;
drop table query_access;
drop table "query";

drop table color;

drop table "database";
drop table jdbc_driver;

drop table "grant";
drop table team;

drop table "user";

drop table property;

drop function track_user_security();
drop function track_user_status();
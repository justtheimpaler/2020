-- Destructive: development databases only.
set search_path to twenty_twenty;

drop table if exists twenty_twenty.query_execution_log;

drop table user_status_history;
drop table maintainer_database;

drop table query_parameter;
drop table query_access;
drop table saved_query;

drop table color;

drop table query_database;
drop table app_user;

drop table property;
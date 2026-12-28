-- Destructive: development databases only.
set search_path to public;

drop table if exists public.query_execution_log;

drop table public.user_status_history;
drop table public.maintainer_database;

drop table public.query_parameter;
drop table public.query_access;
drop table public."query";

drop table public.color;

drop table public."database";
drop table jdbc_driver;

drop table public."user";

drop table public.property;

drop function public.track_user_security();
drop function public.track_user_status();
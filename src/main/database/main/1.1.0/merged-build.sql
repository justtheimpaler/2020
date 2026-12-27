-- Allow persisted minimum/maximum bounds for whole-year parameters.
set search_path to twenty_twenty;

alter table query_parameter drop constraint if exists query_parameter_check1;
alter table query_parameter drop constraint if exists query_parameter_bounds_type_check;
alter table query_parameter add constraint query_parameter_bounds_type_check
  check (type in ('NUMERIC', 'YEAR') or (minimum is null and maximum is null));

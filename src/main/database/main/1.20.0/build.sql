set search_path to twenty_twenty;

alter table query_parameter drop constraint if exists query_parameter_type_check;
alter table query_parameter add constraint query_parameter_type_check check (type in (
  'STRING', 'NUMERIC', 'DATE', 'DATETIME', 'BOOLEAN', 'DATE_RANGE', 'DATE_TIME_RANGE',
  'YEAR', 'YEAR_MONTH', 'YEAR_RANGE', 'YEAR_MONTH_RANGE', 'SET_OF_WEEKDAYS', 'HOUR', 'HOUR_RANGE',
  'STRING_SELECT_ONE_RADIO', 'NUMERIC_SELECT_ONE_RADIO',
  'STRING_SELECT_ONE_DROPDOWN', 'NUMERIC_SELECT_ONE_DROPDOWN',
  'STRING_SELECT_MANY', 'NUMERIC_SELECT_MANY'
));

alter table query_parameter drop constraint if exists query_parameter_option_values_check;
alter table query_parameter add constraint query_parameter_option_values_check check (
  (type in ('STRING_SELECT_ONE_RADIO', 'NUMERIC_SELECT_ONE_RADIO',
    'STRING_SELECT_ONE_DROPDOWN', 'NUMERIC_SELECT_ONE_DROPDOWN',
    'STRING_SELECT_MANY', 'NUMERIC_SELECT_MANY')
    and option_values is not null and length(btrim(option_values)) between 1 and 4096)
  or (type not in ('STRING_SELECT_ONE_RADIO', 'NUMERIC_SELECT_ONE_RADIO',
    'STRING_SELECT_ONE_DROPDOWN', 'NUMERIC_SELECT_ONE_DROPDOWN',
    'STRING_SELECT_MANY', 'NUMERIC_SELECT_MANY') and option_values is null)
);

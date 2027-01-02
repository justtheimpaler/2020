insert into property (name, value) values ('APP_BADGE','FULLY FUNCTIONAL DEMO');

insert into team (id, name, created_at, created_by, enabled) values
  (1, 'Accounting Team', current_timestamp, 1, true),
  (2, 'Sales Team', current_timestamp, 1, true),
  (3, 'Bakery and R&D Team', current_timestamp, 1, true),
  (4, 'Monitoring', current_timestamp, 1, true);

insert into "user" (id, username, password_hash) values 
  (3,'macc',       '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re'),
  (4,'msal',       '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re'),
  (5,'acc',        '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re'),
  (6,'sal',        '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re'),
  (7,'mbak',       '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re'),
  (8,'bak',        '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re'),
  (9, 'mm',        '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re'),
  (10,'mu',        '$2a$10$10I2SkbRylyLRtxmQUzSv.gkvHKKYAzUc4dBhKWQzXeDB02zGY6Re');

insert into profile (id, username, user_id, team_id, created_by, created_at, enabled, security_version) values
									  (3,  'macc',   3,       1,       1,   current_timestamp, true,   0),
									  (4,  'msal',   4,       2,       1,   current_timestamp, true,   0),
									  (5,  'acc',    5,       1,       1,   current_timestamp, true,   0),
									  (6,  'sal',    6,       2,       1,   current_timestamp, true,   0),
									  (7,  'mbak',   7,       3,       1,   current_timestamp, true,   0),
									  (8,  'bak',    8,       3,       1,   current_timestamp, true,   0),
									  (9,  'mm',     9,       1,       1,   current_timestamp, true,   0),
									  (10, 'mu',     10,      1,       1,   current_timestamp, true,   0),
									  (11, 'mm',     9,       2,       1,   current_timestamp, true,   0),
									  (12, 'mu',     10,      2,       1,   current_timestamp, true,   0);

insert into role (id,  name,                      team_id, role_type,         created_by, created_at, enabled) values
                 (211, 'Database Query Operator', 1,       'TEAM MAINTAINER', 1,          current_timestamp, true),
                 (212, 'End User',                1,       'QUERY USER',      1,          current_timestamp, true),
                 (213, 'Query Developer',         2,       'TEAM MAINTAINER', 1,          current_timestamp, true),
                 (214, 'Data Analyst',            2,       'QUERY USER',      1,          current_timestamp, true),
                 (215, 'Query Designer',          3,       'TEAM MAINTAINER', 1,          current_timestamp, true),
                 (216, 'Reporting User',          3,       'QUERY USER',      1,          current_timestamp, true);
insert into "grant" (id,   user_id, role_id, granted_by, granted_at) values
                    (1010, 3,       211,     1,          current_timestamp),
                    (1020, 3,       212,     1,          current_timestamp),
                    (1011, 5,       212,     1,          current_timestamp),
                    (1012, 4,       213,     1,          current_timestamp),
                    (1013, 6,       214,     1,          current_timestamp),
                    (1014, 7,       215,     1,          current_timestamp),
                    (1015, 8,       216,     1,          current_timestamp),
                    (1016, 9,       211,     1,          current_timestamp),
                    (1017, 11,      213,     1,          current_timestamp),
                    (1018, 10,      212,     1,          current_timestamp),
                    (1019, 12,      214,     1,          current_timestamp);

select setval(pg_get_serial_sequence('user', 'id'), (select max(id) from "user"));
select setval(pg_get_serial_sequence('profile', 'id'), (select max(id) from profile));                   
select setval(pg_get_serial_sequence('team', 'id'), (select max(id) from team));
select setval(pg_get_serial_sequence('role', 'id'), (select max(id) from role));
select setval(pg_get_serial_sequence('grant', 'id'), (select max(id) from "grant"));

select setval(pg_get_serial_sequence('profile', 'id'),
              greatest((select max(id) from profile),
                       (select last_value from "profile_id_seq")),
              (select is_called from "profile_id_seq") or exists(select 1 from profile));

insert into user_status_history(user_id, enabled, source)
select u.id, u.enabled, 'MIGRATION' from profile u;

insert into jdbc_driver (id, database_engine, driver_location, driver_class, created_by, created_at, enabled) values
  (1, 'PostgreSQL', 'postgresql-42.7.15.jar', 'org.postgresql.Driver',       1, current_timestamp, true);

insert into "database" (id, team_id, title, foregroung_color_id, background_color_id, accent_color_id, jdbc_driver_id, created_by, created_at, enabled) values
  (1, 1, 'Accounting',             39,  5,  2, 1, 1, current_timestamp, false),
  (2, 2, 'Sales',                  39,  7, 15, 1, 1, current_timestamp, false),
  (3, 3, 'Research & Development', 39, 29, 12, 1, 1, current_timestamp, false),
  (4, 3, 'Bakery',                 39,  6, 10, 1, 1, current_timestamp, false),
  (5, 4, 'System',                 39,  5,  2, 1, 1, current_timestamp, false);

insert into "query" (id, database_id, team_id, title, description, sql_text,
                       scheduled, email_to, email_subject, created_by, created_at, enabled) values
  (101, 1, 1, 'Account balances', 'Current balances for all accounts.',
   'select id, name, balance from account order by id',
   true, 'accounting@example.com', '20/20 — Account balances', 1, current_timestamp, true),
  (102, 1, 1, 'Account transactions', 'Filter transactions by minimum amount and optional account name.',
   'select t.id, a.name as account, t.type, t.amount from tx t join account a on a.id = t.account_id
    where t.amount >= :minimum_amount and (:account_name is null or a.name = :account_name) order by t.id',
   false, null, null, 1, current_timestamp, true),
  (201, 2, 2, 'Client directory', 'All clients and their VIP status.',
   'select id, name, vip from clients order by name',
   true, null, null, 1, current_timestamp, true),
  (202, 2, 2, 'Orders by date', 'Orders purchased on or after your selected date.',
   'select o.id, c.name as client, o.purchased, o.amount from orders o join clients c on c.id = o.client_id
    where o.purchased >= :from_date order by o.purchased, o.id',
   false, 'sales@example.com', '20/20 — Orders by date', 1, current_timestamp, true);

insert into parameter(query_id, query_scheduled, position, name, label, type, required, validation_pattern, max_length, minimum, maximum) values
  (102, false, 1, 'minimum_amount', 'Minimum amount', 'NUMERIC', true, null, 20, 0, 1000000),
  (102, false, 2, 'account_name', 'Account name', 'STRING', false, '^[A-Za-z0-9_-]+$', 20, null, null),
  (202, false, 1, 'from_date', 'Purchased on or after', 'DATE', true, '^\d{4}-\d{2}-\d{2}$', 10, null, null);

select setval(pg_get_serial_sequence('"database"', 'id'), (select max(id) from "database"));
select setval(pg_get_serial_sequence('"query"', 'id'), (select max(id) from "query"));
-- Users are provisioned with BCrypt hashes. BOOTSTRAP_PASSWORD optionally creates
-- a development user and grants only these four sample queries on first creation.

insert into "query" (id, database_id, team_id, title, description, sql_text, scheduled, created_by, created_at, enabled) values
  (103, 1, 1, 'Transaction totals by account', 'Credit and debit totals, including accounts without transactions.',
   'select a.id, a.name, coalesce(sum(case when t.type = ''CREDIT'' then t.amount else 0 end), 0) as credits,
           coalesce(sum(case when t.type = ''DEBIT'' then t.amount else 0 end), 0) as debits
    from account a left join tx t on t.account_id = a.id group by a.id, a.name order by a.id',
   true, 1, current_timestamp, true),
  (104, 1, 1, 'Accounts by minimum balance', 'Accounts whose balance meets your selected minimum.',
   'select id, name, balance from account where balance >= :minimum_balance order by balance desc, id',
   false, 1, current_timestamp, true),
  (105, 1, 1, 'Transactions by type', 'Credit or debit transactions with their account names.',
   'select t.id, a.name as account, t.type, t.amount from tx t join account a on a.id = t.account_id
    where t.type = :transaction_type order by t.id',
   false, 1, current_timestamp, true),
  (203, 2, 2, 'VIP client orders', 'Orders placed by VIP clients.',
   'select o.id, c.name as client, o.purchased, o.amount from orders o join clients c on c.id = o.client_id
    where c.vip = true order by o.purchased, o.id',
   true, 1, current_timestamp, true),
  (204, 2, 2, 'Sales totals by client', 'Order counts and total sales, including clients without orders.',
   'select c.id, c.name, count(o.id) as order_count, coalesce(sum(o.amount), 0) as total_sales
    from clients c left join orders o on o.client_id = c.id group by c.id, c.name order by c.name, c.id',
   false, 1, current_timestamp, true),
  (205, 2, 2, 'Orders in date range', 'Orders purchased between the selected dates, inclusive.',
   'select o.id, c.name as client, o.purchased, o.amount from orders o join clients c on c.id = o.client_id
    where o.purchased between :from_date and :to_date order by o.purchased, o.id',
   false, 1, current_timestamp, true)
on conflict (id) do nothing;

insert into parameter (query_id, query_scheduled, position, name, label, type, required,
                            validation_pattern, max_length, minimum, maximum,option_values) values
  (104, false, 1, 'minimum_balance', 'Minimum balance', 'NUMERIC', true, null, 20, 0, 1000000, null),
  (105, false, 1, 'transaction_type', 'Transaction type (CREDIT or DEBIT)','STRING_SELECT_ONE_RADIO',true,null,null,null,null,'CREDIT,DEBIT'),
  (205, false, 1, 'from_date', 'Purchased from', 'DATE', true, '^\d{4}-\d{2}-\d{2}$', 10, null, null, null),
  (205, false, 2, 'to_date', 'Purchased through', 'DATE', true, '^\d{4}-\d{2}-\d{2}$', 10, null, null, null)
on conflict (query_id, name) do nothing;

select setval(pg_get_serial_sequence('query', 'id'),
              greatest((select max(id) from "query"),
                       (select last_value from "query_id_seq")));
                       

do $$
declare
  report record;
  report_id bigint;
begin

  for report in
    select * from (values
      (3, 'Research project progress',
       'Project leads, budgets, goal counts, task counts, effort and average task progress. Optionally filter by project status.',
       $query$with goal_totals as (
         select project_id, count(*) as goal_count from goals group by project_id
       ), task_totals as (
         select g.project_id, count(t.id) as task_count,
           count(t.id) filter (where t.status = 'COMPLETED') as completed_tasks,
           coalesce(sum(t.estimated_hours), 0) as estimated_hours,
           round(avg(t.progress_percent), 1) as progress_percent
         from goals g left join tasks t on t.goal_id = g.id group by g.project_id
       )
       select p.id as project_id, p.code, p.name as project, p.status,
         a.name as project_lead, p.starts_on, p.ends_on, p.budget,
         coalesce(g.goal_count, 0) as goal_count,
         coalesce(t.task_count, 0) as task_count,
         coalesce(t.completed_tasks, 0) as completed_tasks,
         coalesce(t.estimated_hours, 0) as estimated_hours,
         coalesce(t.progress_percent, 0) as progress_percent
       from projects p join assignees a on a.id = p.lead_assignee_id
       left join goal_totals g on g.project_id = p.id
       left join task_totals t on t.project_id = p.id
       where cast(:project_status as text) is null or p.status = cast(:project_status as text)
       order by p.code, p.id$query$,
       '[{"name":"project_status","label":"Project status (optional)","type":"STRING","required":false,"pattern":"^(PLANNED|ACTIVE|ON_HOLD|COMPLETED)$","maxLength":20}]'::jsonb),
      (3, 'Research goal timelines',
       'Goals, owners and ordered timeline phases, including goals with no phases. Optionally filter by exact project code, such as RD-001.',
       $query$select p.code as project_code, p.name as project,
         g.id as goal_id, g.title as goal, g.status as goal_status,
         owner.name as goal_owner, g.success_criteria, g.starts_on as goal_starts_on, g.due_on,
         tl.id as timeline_id, tl.phase_order, tl.title as phase,
         phase_owner.name as phase_owner, tl.starts_on as phase_starts_on, tl.ends_on as phase_ends_on
       from projects p join goals g on g.project_id = p.id
       join assignees owner on owner.id = g.owner_assignee_id
       left join timelines tl on tl.goal_id = g.id
       left join assignees phase_owner on phase_owner.id = tl.assignee_id
       where cast(:project_code as text) is null or p.code = cast(:project_code as text)
       order by p.code, g.starts_on, g.id, tl.phase_order, tl.id$query$,
       '[{"name":"project_code","label":"Project code (optional)","type":"STRING","required":false,"maxLength":20}]'::jsonb),
      (3, 'Research task backlog',
       'Unfinished tasks due on or before the selected date, with their project, goal, phase, assignee, priority and remaining estimated hours.',
       $query$select t.id as task_id, p.code as project_code, g.title as goal,
         tl.title as phase, t.title as task, a.name as assignee,
         t.status, t.priority, t.starts_on, t.due_on, t.estimated_hours, t.progress_percent,
         round(t.estimated_hours * (100 - t.progress_percent) / 100, 1) as remaining_hours
       from tasks t join goals g on g.id = t.goal_id
       join projects p on p.id = g.project_id
       join timelines tl on tl.id = t.timeline_id and tl.goal_id = t.goal_id
       join assignees a on a.id = t.assignee_id
       where t.status <> 'COMPLETED' and t.due_on <= cast(:due_through as date)
         and (cast(:task_status as text) is null or t.status = cast(:task_status as text))
       order by t.due_on, p.code, t.id$query$,
       '[{"name":"due_through","label":"Due on or before","type":"DATE","required":true,"pattern":"^[0-9]{4}-[0-9]{2}-[0-9]{2}$","maxLength":10},{"name":"task_status","label":"Task status (optional)","type":"STRING","required":false,"pattern":"^(PLANNED|IN_PROGRESS|BLOCKED)$","maxLength":20}]'::jsonb),
      (3, 'Research assignee workload',
       'All researchers, including those without tasks, with capacity, task counts and remaining estimated effort. Remaining hours are backlog, not weekly utilization.',
       $query$select a.id as assignee_id, a.name, a.specialty, a.active, a.weekly_capacity_hours,
         count(t.id) as task_count,
         count(t.id) filter (where t.status = 'COMPLETED') as completed_tasks,
         count(t.id) filter (where t.status <> 'COMPLETED') as open_tasks,
         count(t.id) filter (where t.status = 'BLOCKED') as blocked_tasks,
         round(coalesce(sum(t.estimated_hours * (100 - t.progress_percent) / 100), 0), 1) as remaining_hours
       from assignees a left join tasks t on t.assignee_id = a.id
       group by a.id, a.name, a.specialty, a.active, a.weekly_capacity_hours
       order by remaining_hours desc, a.name, a.id$query$,
       '[]'::jsonb),
      (4, 'Bakery operating summary',
       'Every bakery with separate baker, product and order counts, open orders and completed-order value. Totals use historical item prices without multiplying orders by their lines.',
       $query$with baker_totals as (
         select bakery_id, count(*) as baker_count from bakers group by bakery_id
       ), product_totals as (
         select bakery_id, count(*) as product_count from baking_products group by bakery_id
       ), order_values as (
         select order_id, sum(line_total) as order_total from baking_order_items group by order_id
       ), order_totals as (
         select o.bakery_id, count(o.id) as order_count,
           count(o.id) filter (where o.status not in ('COMPLETED', 'CANCELLED')) as open_orders,
           coalesce(sum(v.order_total) filter (where o.status = 'COMPLETED'), 0) as completed_order_value
         from baking_orders o left join order_values v on v.order_id = o.id group by o.bakery_id
       )
       select b.id as bakery_id, b.code, b.name as bakery, b.city, b.active,
         coalesce(k.baker_count, 0) as baker_count, coalesce(p.product_count, 0) as product_count,
         coalesce(o.order_count, 0) as order_count, coalesce(o.open_orders, 0) as open_orders,
         coalesce(o.completed_order_value, 0) as completed_order_value
       from bakeries b left join baker_totals k on k.bakery_id = b.id
       left join product_totals p on p.bakery_id = b.id
       left join order_totals o on o.bakery_id = b.id
       order by b.name, b.id$query$,
       '[]'::jsonb),
      (4, 'Baker order workload',
       'Bakers and their outstanding order counts, nearest deadlines and order values. Completed and cancelled orders are excluded; bakers with no open orders remain visible.',
       $query$with order_values as (
         select order_id, sum(line_total) as order_total from baking_order_items group by order_id
       )
       select k.id as baker_id, k.name as baker, b.name as bakery, k.specialty, k.active,
         count(o.id) as open_orders, min(o.required_by) as next_deadline,
         coalesce(sum(v.order_total), 0) as open_order_value
       from bakers k join bakeries b on b.id = k.bakery_id
       left join baking_orders o on o.assigned_baker_id = k.id and o.bakery_id = k.bakery_id
         and o.status not in ('COMPLETED', 'CANCELLED')
       left join order_values v on v.order_id = o.id
       where cast(:bakery_id as numeric) is null or b.id = cast(:bakery_id as numeric)
       group by k.id, k.name, b.name, k.specialty, k.active
       order by open_orders desc, k.name, k.id$query$,
       '[{"name":"bakery_id","label":"Bakery ID (optional)","type":"NUMERIC","required":false,"pattern":"^[1-9][0-9]{0,8}$","maxLength":9,"minimum":1,"maximum":999999999}]'::jsonb),
      (4, 'Baking product catalog',
       'Active products at active bakeries, including their lead baker, price, weight and baking time. Optionally filter by category.',
       $query$select p.id as product_id, p.sku, p.name as product, p.category,
         b.name as bakery, b.city, k.name as lead_baker,
         p.unit_price, p.weight_grams, p.baking_minutes
       from baking_products p join bakeries b on b.id = p.bakery_id
       join bakers k on k.id = p.lead_baker_id and k.bakery_id = p.bakery_id
       where p.active and b.active
         and (cast(:category as text) is null or p.category = cast(:category as text))
       order by b.name, p.category, p.name, p.id$query$,
       '[{"name":"category","label":"Product category (optional)","type":"STRING","required":false,"pattern":"^(BREAD|PASTRY|CAKE|COOKIE|BREAKFAST)$","maxLength":20}]'::jsonb),
      (4, 'Baking orders by date',
       'Orders placed within an inclusive UTC date range, optionally filtered by bakery and status. Includes historical order totals and assigned bakers.',
       $query$with order_values as (
         select order_id, sum(line_total) as order_total from baking_order_items group by order_id
       )
       select o.id as order_id, o.order_number, b.name as bakery, o.customer_name,
         k.name as assigned_baker, o.status, o.ordered_at, o.required_by, o.completed_at,
         coalesce(v.order_total, 0) as order_total
       from baking_orders o join bakeries b on b.id = o.bakery_id
       join bakers k on k.id = o.assigned_baker_id and k.bakery_id = o.bakery_id
       left join order_values v on v.order_id = o.id
       where o.ordered_at >= (cast(cast(:from_date as date) as timestamp) at time zone 'UTC')
         and o.ordered_at < (cast(cast(:to_date as date) + 1 as timestamp) at time zone 'UTC')
         and (cast(:bakery_id as numeric) is null or o.bakery_id = cast(:bakery_id as numeric))
         and (cast(:order_status as text) is null or o.status = cast(:order_status as text))
       order by o.ordered_at, o.id$query$,
       '[{"name":"from_date","label":"Placed from (UTC)","type":"DATE","required":true,"pattern":"^[0-9]{4}-[0-9]{2}-[0-9]{2}$","maxLength":10},{"name":"to_date","label":"Placed through (UTC)","type":"DATE","required":true,"pattern":"^[0-9]{4}-[0-9]{2}-[0-9]{2}$","maxLength":10},{"name":"bakery_id","label":"Bakery ID (optional)","type":"NUMERIC","required":false,"pattern":"^[1-9][0-9]{0,8}$","maxLength":9,"minimum":1,"maximum":999999999},{"name":"order_status","label":"Order status (optional)","type":"STRING","required":false,"pattern":"^(RECEIVED|CONFIRMED|BAKING|READY|COMPLETED|CANCELLED)$","maxLength":20}]'::jsonb),
      (4, 'Baking order details',
       'Individual order lines, products, quantities, historical prices and line totals. Leave the order number blank to list all lines.',
       $query$select o.id as order_id, o.order_number, b.name as bakery, o.customer_name,
         o.status, o.required_by, p.sku, p.name as product, p.category,
         i.quantity, i.unit_price, i.line_total
       from baking_order_items i
       join baking_orders o on o.id = i.order_id and o.bakery_id = i.bakery_id
       join bakeries b on b.id = i.bakery_id
       join baking_products p on p.id = i.product_id and p.bakery_id = i.bakery_id
       where cast(:order_number as text) is null or o.order_number = cast(:order_number as text)
       order by o.id, i.id$query$,
       '[{"name":"order_number","label":"Order number (optional)","type":"STRING","required":false,"maxLength":30}]'::jsonb),
      (4, 'Baking product sales',
       'Units sold, completed-order counts and historical revenue by product. Includes products without completed sales; cancelled and unfinished orders are excluded.',
       $query$with sales as (
         select i.product_id, count(distinct o.id) as completed_orders,
           sum(i.quantity) as units_sold, sum(i.line_total) as revenue
         from baking_order_items i
         join baking_orders o on o.id = i.order_id and o.bakery_id = i.bakery_id
         where o.status = 'COMPLETED' group by i.product_id
       )
       select p.id as product_id, p.sku, p.name as product, p.category, b.name as bakery,
         coalesce(s.completed_orders, 0) as completed_orders,
         coalesce(s.units_sold, 0) as units_sold, coalesce(s.revenue, 0) as revenue
       from baking_products p join bakeries b on b.id = p.bakery_id
       left join sales s on s.product_id = p.id
       where cast(:category as text) is null or p.category = cast(:category as text)
       order by revenue desc, b.name, p.name, p.id$query$,
       '[{"name":"category","label":"Product category (optional)","type":"STRING","required":false,"pattern":"^(BREAD|PASTRY|CAKE|COOKIE|BREAKFAST)$","maxLength":20}]'::jsonb),
      (4, 'Baking daily revenue',
       'Completed-order counts and historical revenue by bakery and UTC completion date within an inclusive date range. Cancelled and unfinished orders are excluded.',
       $query$with order_values as (
         select order_id, sum(line_total) as order_total from baking_order_items group by order_id
       )
       select cast(o.completed_at at time zone 'UTC' as date) as completion_date,
         b.id as bakery_id, b.name as bakery, count(o.id) as completed_orders,
         coalesce(sum(v.order_total), 0) as revenue
       from baking_orders o join bakeries b on b.id = o.bakery_id
       left join order_values v on v.order_id = o.id
       where o.status = 'COMPLETED'
         and o.completed_at >= (cast(cast(:from_date as date) as timestamp) at time zone 'UTC')
         and o.completed_at < (cast(cast(:to_date as date) + 1 as timestamp) at time zone 'UTC')
       group by cast(o.completed_at at time zone 'UTC' as date), b.id, b.name
       order by completion_date, b.name, b.id$query$,
       '[{"name":"from_date","label":"Completed from (UTC)","type":"DATE","required":true,"pattern":"^[0-9]{4}-[0-9]{2}-[0-9]{2}$","maxLength":10},{"name":"to_date","label":"Completed through (UTC)","type":"DATE","required":true,"pattern":"^[0-9]{4}-[0-9]{2}-[0-9]{2}$","maxLength":10}]'::jsonb)
    ) as definitions(database_id, title, description, sql_text, parameters)
  loop
    insert into "query" (database_id, team_id, title, description, sql_text, scheduled, preview_limit, created_by, created_at, enabled)
    select d.id, d.team_id, report.title, report.description, report.sql_text, false, 10000, 1, current_timestamp, true
    from "database" d
    where d.id = report.database_id
      and not exists (select 1 from "query" q where q.database_id = d.id and q.title = report.title)
    returning id into report_id;

    -- Only newly inserted reports receive parameters. Reruns must not reset admin edits.
    if report_id is not null then
      insert into parameter (query_id, query_scheduled, position, name, label, type, required,
                                   validation_pattern, max_length, minimum, maximum)
      select report_id, false, ordinal::int, p->>'name', p->>'label', p->>'type',
        (p->>'required')::boolean, p->>'pattern', (p->>'maxLength')::int,
        (p->>'minimum')::numeric, (p->>'maximum')::numeric
      from jsonb_array_elements(report.parameters) with ordinality as parameters(p, ordinal);
    end if;
  end loop;
end;
$$;
  
update "query"
set schedule_options = '{
      "dayOfMonth": {"mode": "ALL"},
      "hour": {"mode": "VALUES", "values": [8]},
      "minute": {"mode": "VALUES", "values": [0]},
      "weekday": {"mode": "ALL"},
      "month": {"mode": "ALL"}
    }'::jsonb,
    cron_schedule = '0 0 8 * * ?'
where scheduled
  and schedule_options is null
  and (cron_schedule is null or cron_schedule ~ '^[[:space:]]*$');

update "query"
set schedule_options = '{"hour": {"to": null, "from": null, "mode": "VALUES", "every": null, "values": [18, 22], "lastDay": false}, "month": {"to": null, "from": null, "mode": "VALUES", "every": null, "values": [3, 6, 9, 12], "lastDay": false}, "minute": {"to": null, "from": null, "mode": "VALUES", "every": null, "values": [0], "lastDay": false}, "weekday": {"to": null, "from": null, "mode": "ALL", "every": null, "values": [], "lastDay": false}, "dayOfMonth": {"to": null, "from": null, "mode": "VALUES", "every": null, "values": [], "lastDay": true}}'::jsonb,
    cron_schedule = '0 0 18,22 L 3,6,9,12 ?'
where scheduled
  and id in (103, 203);

update "database" set enabled = false
where enabled and (trim(url) = '' or trim(username) = '');

-- ACCESS

insert into access (role_id, team_id, role_type, query_id, added_by, added_at)
select r.id as role_id, r.team_id, r.role_type, q.id as query_id, 1, current_timestamp
from "query" q
join role r on r.team_id = q.team_id
where r.id in (201, 202, 203);

insert into access (role_id, team_id, role_type, query_id, added_by, added_at)
select r.id as role_id, r.team_id, r.role_type, q.id as query_id, 1, current_timestamp
from "query" q
join role r on r.team_id = q.team_id
where r.id in (212, 214, 216);

-- ACTUAL DATABASES

update "database"
set enabled = true,
    url = 'jdbc:postgresql://192.168.56.200:5418/accounting',
    jdbc_driver_id = 1,
    username = 'user2',
    password = 'pass2'
where id = 1;

update "database"
set enabled = true,
    url = 'jdbc:postgresql://192.168.56.200:5418/sales',
    jdbc_driver_id = 1,
    username = 'user3',
    password = 'pass3'
where id = 2;

update "database"
set enabled = true,
    url = 'jdbc:postgresql://192.168.56.200:5418/rd',
    jdbc_driver_id = 1,
    username = 'user4',
    password = 'pass4'
where id = 3;

update "database"
set enabled = true,
    url = 'jdbc:postgresql://192.168.56.200:5418/baking',
    jdbc_driver_id = 1,
    username = 'user5',
    password = 'pass5'
where id = 4;

update "database"
set enabled = true,
    url = 'jdbc:postgresql://192.168.56.200:5418/data',
    jdbc_driver_id = 1,
    username = 'user1',
    password = 'pass1'
where id = 5;

with palette as (
    select array_agg(id order by id) as ids
    from color
)
update "query" as q
set color_id = p.ids[
    1 + (
        (hashtextextended(q.id::text, 42) & 9223372036854775807)
        % cardinality(p.ids)
    )::integer
]
from palette as p
where cardinality(p.ids) > 0;
   
update "query"
set email_to = 'anne.smith@company.com',
    email_subject = 'Automated Report',
    email_body = 'This is an automated report.'
where scheduled and email_to is null;

-- Test of Parameter Type 1/3

INSERT INTO query (id,team_id,database_id,color_id,title,description,sql_text,preview_limit,scheduled,cron_schedule,schedule_options,attachment_type,email_from,email_to,email_cc,email_subject,email_body,created_by,created_at,modified_by,modified_at,enabled) VALUES (217,1,1,3,'Test of Parameter Types','Test of parameters','select * from purchase
where phase = :phase1 or phase = :phase2 or phase = :phase3 or phase in (:phases) or priority = :p1 or priority = :p2 or priority = :p3 or priority in (:ps)',
   10000,false,null,null,'XLSX',null,null,null,null,null,3,{ts '2027-01-01 17:19:37.604627'},null,null,true);

INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (22,217,false,1,'phase1','phase1 (STRING)','STRING',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (23,217,false,2,'phase2','phase2 (STRING_SELECT_ONE_RADIO)','STRING_SELECT_ONE_RADIO',true,null,null,null,null,'ACCEPTED,CANCELED,FULFILLED');
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (24,217,false,3,'phase3','phase3 (STRING_SELECT_ONE_DROPDOWN)','STRING_SELECT_ONE_DROPDOWN',true,null,null,null,null,'ACCEPTED,REQUESTED,FULFILLED');
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (25,217,false,4,'phases','phases (STRING_SELECT_MANY)','STRING_SELECT_MANY',true,null,null,null,null,'ACCEPTED,REQUESTED,FULFILLED,CANCELED');
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (26,217,false,5,'p1','p1 (NUMERIC)','NUMERIC',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (27,217,false,6,'p2','p2 (NUMERIC_SELECT_ONE_RADIO)','NUMERIC_SELECT_ONE_RADIO',true,null,null,null,null,'1,2,5,10,20,50,100,200,500,1000');
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (28,217,false,7,'p3','p3 (NUMERIC_SELECT_ONE_DROPDOWN)','NUMERIC_SELECT_ONE_DROPDOWN',true,null,null,null,null,'1,2,5,10,20,50,100,200,500,1000');
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (29,217,false,8,'ps','ps (NUMERIC_SELECT_MANY)','NUMERIC_SELECT_MANY',true,null,null,null,null,'1,2,5,10,20,50,100,200,500,1000');

INSERT INTO access (id,role_id,team_id,role_type,query_id,added_by,added_at,removed_by,removed_at) VALUES (22,212,1,'QUERY USER',217,3,{ts '2027-01-01 17:28:01.547099'},null,null);

-- Test of Parameter Type 2/3

INSERT INTO query (id,team_id,database_id,color_id,title,description,sql_text,preview_limit,scheduled,cron_schedule,schedule_options,attachment_type,email_from,email_to,email_cc,email_subject,email_body,created_by,created_at,modified_by,modified_at,enabled) VALUES (218,1,1,13,'Test Parameter Types #2','Test Parameter Types #2','select * from purchase
where :currentyear
   or requested_on = :date
   or fulfilled_at::time = :time
   or fulfilled_at < :ts
   or extract(isodow from requested_on) = :dow
   or extract(year from requested_on) = :year
   or extract(month from requested_on) = :month
   or (extract(year from requested_on) = :ym_year and extract(month from requested_on) = :ym_month)',
   10000,false,null,null,'XLSX',null,null,null,null,null,3,{ts '2027-01-01 17:37:07.257573'},null,null,true);

INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (30,218,false,1,'currentyear','Current Year? BOOLEAN','BOOLEAN',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (31,218,false,2,'date','Date (DATE)','DATE',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (32,218,false,3,'time','Time (TIME)','TIME',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (33,218,false,4,'ts','Date and Time (DATETIME)','DATETIME',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (34,218,false,5,'dow','Weekday (WEEKDAY)','WEEKDAY',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (35,218,false,6,'year','Year (YEAR)','YEAR',true,null,null,1900,2100,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (36,218,false,7,'month','Month (MONTH)','MONTH',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (37,218,false,8,'ym','Year/Month (YEAR_MONTH)','YEAR_MONTH',true,null,null,null,null,null);

INSERT INTO access (id,role_id,team_id,role_type,query_id,added_by,added_at,removed_by,removed_at) VALUES (23,212,1,'QUERY USER',218,3,{ts '2027-01-01 17:37:07.257573'},null,null);

-- Test of Parameter Type 3/3

INSERT INTO query (id,team_id,database_id,color_id,title,description,sql_text,preview_limit,scheduled,cron_schedule,schedule_options,attachment_type,email_from,email_to,email_cc,email_subject,email_body,created_by,created_at,modified_by,modified_at,enabled) VALUES (219,1,1,13,'Test Parameter Types #3','Test Parameter Types #2','select * from purchase
where requested_on between :dr_from and :dr_to
   or fulfilled_at::time between :tr_from and :tr_to
   or fulfilled_at between :tsr_from and :tsr_to
   or extract(isodow from requested_on) in (:dows)
   or extract(year from requested_on) between :yr_from and :yr_to
   or (requested_on >= make_date(:ymr_from_year, :ymr_from_month, 1)
       and requested_on < make_date(:ymr_to_year, :ymr_to_month, 1) + interval ''1 month'')',
   10000,false,null,null,'XLSX',null,null,null,null,null,3,{ts '2027-01-01 17:42:38.806943'},null,null,true);
   

INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (38,219,false,1,'dr','Date Range (DATE_RANGE)','DATE_RANGE',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (39,219,false,2,'tr','Time Range (TIME_RANGE)','TIME_RANGE',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (40,219,false,3,'tsr','Date and Time Range (DATE_TIME_RANGE)','DATE_TIME_RANGE',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (41,219,false,4,'dows','Weekdays (SET_OF_WEEKDAYS)','SET_OF_WEEKDAYS',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (42,219,false,5,'yr','Year Range (YEAR_RANGE)','YEAR_RANGE',true,null,null,null,null,null);
INSERT INTO parameter (id,query_id,query_scheduled,position,name,label,type,required,validation_pattern,max_length,minimum,maximum,option_values) VALUES (43,219,false,6,'ymr','Year/Month Range (YEAR_MONTH_RANGE)','YEAR_MONTH_RANGE',true,null,null,null,null,null);

INSERT INTO access (id,role_id,team_id,role_type,query_id,added_by,added_at,removed_by,removed_at) VALUES (24,212,1,'QUERY USER',219,3,{ts '2027-01-01 17:44:12.604124'},null,null);
   

select setval(pg_get_serial_sequence('query', 'id'), (select max(id) from query));                   
select setval(pg_get_serial_sequence('parameter', 'id'), (select max(id) from parameter));                   
select setval(pg_get_serial_sequence('access', 'id'), (select max(id) from access));                   
    
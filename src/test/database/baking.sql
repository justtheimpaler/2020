-- Run only against a disposable baking database after baking/1.0.0/build.sql.
-- Example: psql "$TEST_BAKING_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/baking.sql
-- Test data changes roll back; identity sequence values may advance.
begin;
set local search_path to public;

do $$
declare
  sample record;
  actual_count bigint;
  next_id bigint;
  snapshot_price numeric(8,2);
begin
  for sample in
    select * from (values
      ('bakeries', 30), ('bakers', 180), ('baking_products', 600),
      ('baking_orders', 3000), ('baking_order_items', 6000)
    ) as expected(table_name, row_count)
  loop
    execute format('select count(*) from %I', sample.table_name) into actual_count;
    if actual_count <> sample.row_count then
      raise exception 'Expected % rows in %, found %', sample.row_count, sample.table_name, actual_count;
    end if;
    select nextval(pg_get_serial_sequence(sample.table_name, 'id')) into next_id;
    if next_id <= sample.row_count then
      raise exception 'Identity sequence for % would collide with seed IDs', sample.table_name;
    end if;
  end loop;

  if exists (
    select 1 from bakeries b
    where (select count(*) from bakers k where k.bakery_id = b.id) <> 6
       or (select count(*) from baking_products p where p.bakery_id = b.id) <> 20
       or (select count(*) from baking_orders o where o.bakery_id = b.id) <> 100
  ) then raise exception 'Every sample bakery must have six bakers, twenty products and one hundred orders'; end if;

  if exists (
    select 1 from baking_orders o
    where (select count(*) from baking_order_items i where i.order_id = o.id) <> 2
  ) then raise exception 'Every sample order must contain two distinct product lines'; end if;

  if exists (
    select 1 from baking_order_items i
    join baking_orders o on o.id = i.order_id
    join baking_products p on p.id = i.product_id
    where i.bakery_id <> o.bakery_id or i.bakery_id <> p.bakery_id
       or i.line_total <> i.quantity * i.unit_price or i.unit_price <> p.unit_price
  ) then raise exception 'Seed order items must use local products, initial catalog prices and correct totals'; end if;

  if exists (
    select 1 from baking_orders o join bakers k on k.id = o.assigned_baker_id
    where o.bakery_id <> k.bakery_id or o.required_by < o.ordered_at
       or o.completed_at < o.ordered_at
       or ((o.status = 'COMPLETED') <> (o.completed_at is not null))
  ) then raise exception 'Seed orders must have local bakers and consistent dates and completion'; end if;

  if exists (
    select 1 from bakeries b
    where (select count(distinct status) from baking_orders o where o.bakery_id = b.id) <> 6
  ) then raise exception 'Every sample bakery must have all six order statuses'; end if;

  if exists (
    select 1 from bakers k where not exists (select 1 from baking_orders o where o.assigned_baker_id = k.id)
  ) then raise exception 'Every sample baker must have assigned orders'; end if;

  if exists (
    select 1 from baking_products p where not exists (select 1 from baking_order_items i where i.product_id = p.id)
  ) then raise exception 'Every sample product must appear in an order'; end if;

  begin
    update baking_products set lead_baker_id = 7 where id = 1;
    raise exception 'A product must reject a lead baker from another bakery';
  exception when foreign_key_violation then null;
  end;

  begin
    update baking_orders set assigned_baker_id = 7 where id = 1;
    raise exception 'An order must reject a baker from another bakery';
  exception when foreign_key_violation then null;
  end;

  begin
    update baking_order_items set product_id = 21 where id = 1;
    raise exception 'An order item must reject a product from another bakery';
  exception when foreign_key_violation then null;
  end;

  begin
    update baking_order_items set order_id = 2 where id = 1;
    raise exception 'An order item must reject an order from another bakery';
  exception when foreign_key_violation then null;
  end;

  begin
    delete from bakeries where id = 1;
    raise exception 'Deleting a bakery must not orphan its records';
  exception when foreign_key_violation then null;
  end;

  begin
    update baking_orders set required_by = ordered_at - interval '1 minute' where id = 1;
    raise exception 'An order must reject a deadline before it was placed';
  exception when check_violation then null;
  end;

  begin
    update baking_orders set status = 'UNKNOWN' where id = 1;
    raise exception 'Orders must reject invalid statuses';
  exception when check_violation then null;
  end;

  begin
    update baking_orders set status = 'COMPLETED' where id = 1;
    raise exception 'Completed orders must have a completion timestamp';
  exception when check_violation then null;
  end;

  begin
    update baking_order_items set quantity = 0 where id = 1;
    raise exception 'Order quantities must be positive';
  exception when check_violation then null;
  end;

  begin
    update baking_products set unit_price = -1 where id = 1;
    raise exception 'Product prices must be positive';
  exception when check_violation then null;
  end;

  -- Historical order prices survive catalog price changes.
  select unit_price into snapshot_price from baking_order_items where id = 1;
  update baking_products set unit_price = unit_price + 5
    where id = (select product_id from baking_order_items where id = 1);
  if (select unit_price from baking_order_items where id = 1) <> snapshot_price then
    raise exception 'Changing a catalog price must not alter an existing order price';
  end if;

  update baking_order_items set quantity = quantity + 1 where id = 1;
  if exists (select 1 from baking_order_items where id = 1 and line_total <> quantity * unit_price) then
    raise exception 'Line totals must recalculate when quantities change';
  end if;
end;
$$;

select 'bakeries' as table_name, count(*) as row_count from bakeries
union all select 'bakers', count(*) from bakers
union all select 'baking_products', count(*) from baking_products
union all select 'baking_orders', count(*) from baking_orders
union all select 'baking_order_items', count(*) from baking_order_items;

rollback;

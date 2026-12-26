-- Destructive: use only for disposable baking databases.
-- Drop children first without cascading into unrelated objects.
drop table baking_order_items;
drop table baking_orders;
drop table baking_products;
drop table bakers;
drop table bakeries;

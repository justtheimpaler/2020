-- Index-only upgrade for existing Sales databases; apply after 1.0.0.
create index if not exists orders_client_idx on public.orders(client_id);

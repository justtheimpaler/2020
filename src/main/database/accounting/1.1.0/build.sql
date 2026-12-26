-- Index-only upgrade for existing Accounting databases; apply after 1.0.0.
create index if not exists tx_account_idx on public.tx(account_id);

-- Index-only upgrade for existing email queues; apply after 1.0.0.
create index if not exists attachment_email_idx on public.attachment(email_id);

-- Read-only assertion for each migrated catalog or secondary PostgreSQL database.
-- Run using psql with ON_ERROR_STOP=1. Does not connect to other databases.
do $$
declare
  missing text;
begin
  select string_agg(format('%I.%I (%I)', n.nspname, t.relname, f.conname), ', ' order by n.nspname, t.relname, f.conname)
  into missing
  from pg_constraint f
  join pg_class t on t.oid = f.conrelid
  join pg_namespace n on n.oid = t.relnamespace
  where f.contype = 'f' and n.nspname in ('twenty_twenty', 'public')
    and not exists (
      select 1 from pg_index i
      join pg_class ix on ix.oid = i.indexrelid
      join pg_am am on am.oid = ix.relam
      where i.indrelid = f.conrelid and i.indisvalid and i.indisready
        and i.indpred is null and i.indexprs is null and am.amname = 'btree'
        and i.indnkeyatts >= cardinality(f.conkey)
        and array(select k.attnum from unnest(i.indkey) with ordinality as k(attnum, position)
                  where k.position <= cardinality(f.conkey)) @> f.conkey
    );
  if missing is not null then
    raise exception 'Foreign keys without a covering leading-column index: %', missing;
  end if;
end;
$$;

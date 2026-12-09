begin;

create temporary table t06_operations (
  owner_id uuid not null,
  operation_id uuid not null,
  payload jsonb not null,
  primary key (owner_id, operation_id)
) on commit drop;

create function pg_temp.t06_accept(p_owner uuid, p_id uuid, p_payload jsonb)
returns text language plpgsql as $$
declare previous jsonb;
begin
  insert into t06_operations(owner_id, operation_id, payload)
  values (p_owner, p_id, p_payload)
  on conflict do nothing;
  if found then return 'accepted'; end if;
  select payload into strict previous from t06_operations
  where owner_id = p_owner and operation_id = p_id;
  if previous <> p_payload then return 'conflict'; end if;
  return 'duplicate';
end;
$$;

do $$
declare
  account_a uuid := '10101010-aaaa-4aaa-8aaa-101010101010';
  account_b uuid := '20202020-bbbb-4bbb-8bbb-202020202020';
  op uuid := '30303030-cccc-4ccc-8ccc-303030303030';
  payload jsonb := '{"field":"title","value":"one"}';
begin
  if pg_temp.t06_accept(account_a, op, payload) <> 'accepted' then raise exception 'first insert failed'; end if;
  if pg_temp.t06_accept(account_a, op, payload) <> 'duplicate' then raise exception 'retry failed'; end if;
  if pg_temp.t06_accept(account_a, op, '{"field":"title","value":"changed"}') <> 'conflict' then raise exception 'conflicting UUID accepted'; end if;
  if pg_temp.t06_accept(account_b, op, payload) <> 'accepted' then raise exception 'account scoping failed'; end if;
  if (select count(*) from t06_operations) <> 2 then raise exception 'unexpected row count'; end if;
end;
$$;
rollback;
select 'T06_IDEMPOTENCY_SPIKE_OK' as result;

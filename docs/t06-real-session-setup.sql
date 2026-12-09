begin;
create table public.t06_test_operations (
  owner_id uuid not null default auth.uid(),
  operation_id uuid not null,
  payload jsonb not null,
  primary key (owner_id, operation_id)
);
alter table public.t06_test_operations enable row level security;
revoke all on public.t06_test_operations from public, anon, authenticated;
grant select, insert, delete on public.t06_test_operations to authenticated;
create policy t06_test_select on public.t06_test_operations for select to authenticated using (owner_id = (select auth.uid()));
create policy t06_test_insert on public.t06_test_operations for insert to authenticated with check (owner_id = (select auth.uid()));
create policy t06_test_delete on public.t06_test_operations for delete to authenticated using (owner_id = (select auth.uid()));
create function public.t06_test_accept(p_id uuid, p_payload jsonb)
returns text language plpgsql security invoker set search_path = '' as $$
declare previous jsonb;
begin
  if (select auth.uid()) is null then raise exception 'authentication required' using errcode = '42501'; end if;
  insert into public.t06_test_operations(owner_id, operation_id, payload)
    values ((select auth.uid()), p_id, p_payload) on conflict do nothing;
  if found then return 'accepted'; end if;
  select payload into strict previous from public.t06_test_operations
    where owner_id = (select auth.uid()) and operation_id = p_id;
  if previous <> p_payload then return 'conflict'; end if;
  return 'duplicate';
end;
$$;
revoke all on function public.t06_test_accept(uuid, jsonb) from public, anon, authenticated;
grant execute on function public.t06_test_accept(uuid, jsonb) to authenticated;
commit;

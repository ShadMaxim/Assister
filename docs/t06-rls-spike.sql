begin;
create temporary table t06_owned_operations (
  owner_id uuid not null,
  operation_id uuid not null,
  payload jsonb not null,
  primary key (owner_id, operation_id)
) on commit drop;
alter table t06_owned_operations enable row level security;
grant select, insert, update, delete on t06_owned_operations to authenticated;
create policy t06_select on t06_owned_operations for select to authenticated using (owner_id = (select auth.uid()));
create policy t06_insert on t06_owned_operations for insert to authenticated with check (owner_id = (select auth.uid()));
create policy t06_update on t06_owned_operations for update to authenticated using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));
create policy t06_delete on t06_owned_operations for delete to authenticated using (owner_id = (select auth.uid()));
set local role authenticated;
select set_config('request.jwt.claim.sub','10101010-aaaa-4aaa-8aaa-101010101010',true);
insert into t06_owned_operations values ('10101010-aaaa-4aaa-8aaa-101010101010','30303030-cccc-4ccc-8ccc-303030303030','{"value":"one"}');
select set_config('request.jwt.claim.sub','20202020-bbbb-4bbb-8bbb-202020202020',true);
do $$ declare affected integer; begin
  if (select count(*) from t06_owned_operations) <> 0 then raise exception 'foreign row visible'; end if;
  update t06_owned_operations set payload = '{"value":"changed"}';
  get diagnostics affected = row_count;
  if affected <> 0 then raise exception 'foreign row updated'; end if;
  delete from t06_owned_operations;
  get diagnostics affected = row_count;
  if affected <> 0 then raise exception 'foreign row deleted'; end if;
  begin
    insert into t06_owned_operations values ('10101010-aaaa-4aaa-8aaa-101010101010','40404040-dddd-4ddd-8ddd-404040404040','{}');
    raise exception 'forged owner accepted';
  exception when insufficient_privilege then null; end;
end $$;
reset role;
rollback;
select 'T06_RLS_SPIKE_OK' as result;

-- Isolated Y01 experiment: all DDL and data are rolled back; never a migration.
begin;
set local lock_timeout = '2s';
set local statement_timeout = '15s';
-- Y01 draft, NOT A MIGRATION. Only card title and description; direct-write bypass remains open.
-- Do not deploy: broader protocol, permissions and concurrency tests are incomplete.
create schema if not exists assister_private;
create table assister_private.y01_operation_receipts (
 workspace_id uuid not null references public.workspaces(id) on delete cascade,
 operation_id uuid not null,
 owner_id uuid not null,
 request jsonb not null,
 outcome text not null,
 primary key(workspace_id, operation_id)
);
alter table assister_private.y01_operation_receipts enable row level security;
revoke all on assister_private.y01_operation_receipts from public, anon, authenticated;

create function assister_private.y01_set_card_text(p_workspace uuid,p_operation uuid,p_card text,p_field text,p_value text)
returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid();
 v_request jsonb;
 v_prior jsonb;
 v_outcome text;
begin
 -- Serialize participating operations for this workspace before touching receipts or data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_field is null or p_field not in ('title','description') or p_value is null or (p_field='title' and length(trim(p_value))=0) or length(p_value)>10000 then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','set','field',p_field,'value',p_value);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 update public.cards set title=case when p_field='title' then p_value else title end, description=case when p_field='description' then p_value else description end, updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_set_card_text(uuid,uuid,text,text,text) from public, anon, authenticated;
grant usage on schema assister_private to authenticated;
grant execute on function assister_private.y01_set_card_text(uuid,uuid,text,text,text) to authenticated;
create function public.y01_set_card_text(p_workspace uuid,p_operation uuid,p_card text,p_field text,p_value text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_text(p_workspace,p_operation,p_card,p_field,p_value);
$$;
revoke all on function public.y01_set_card_text(uuid,uuid,text,text,text) from public, anon, authenticated;
grant execute on function public.y01_set_card_text(uuid,uuid,text,text,text) to authenticated;

-- Y01 experiment only: requires y01-card-text-draft.sql; NOT a migration.
-- Direct writes still bypass receipts. Do not deploy this incomplete protocol.
create function assister_private.y01_delete_card(
 p_workspace uuid, p_operation uuid, p_card text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
 v_deleted_at bigint; v_now bigint;
begin
 -- Serialize participating operations for this workspace before touching receipts or data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or length(p_card)=0 or length(p_card)>512 then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','delete');
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 -- A row lock serializes deletion with updates to the same card. Missing and foreign
 -- cards are indistinguishable; a deleted card is not resurrected by another delete.
 select deleted_at into v_deleted_at from public.cards
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 if v_deleted_at is null then
  v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
  update public.cards set deleted_at=v_now, updated_at=v_now
  where workspace_id=p_workspace and owner_id=v_uid and id=p_card;
 end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_delete_card(uuid,uuid,text) from public, anon, authenticated;
grant execute on function assister_private.y01_delete_card(uuid,uuid,text) to authenticated;
create function public.y01_delete_card(p_workspace uuid,p_operation uuid,p_card text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_delete_card(p_workspace,p_operation,p_card);
$$;
revoke all on function public.y01_delete_card(uuid,uuid,text) from public, anon, authenticated;
grant execute on function public.y01_delete_card(uuid,uuid,text) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','delete-test-card','A original','','a',false,0,1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','rollback-test-card','rollback','','b',false,0,1,1),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','delete-test-card','B untouched','','a',false,0,1,1),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','foreign-only-card','B private','','b',false,0,1,1);
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; original_deleted bigint; begin
 outcome:=public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','delete-test-card');
 if outcome <> 'accepted' then raise exception 'delete failed'; end if;
 select deleted_at into strict original_deleted from public.cards where workspace_id='61000000-0000-4000-8000-000000000001' and id='delete-test-card';
 if original_deleted is null then raise exception 'missing tombstone'; end if;
 outcome:=public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','delete-test-card');
 if outcome <> 'accepted' then raise exception 'same operation retry failed'; end if;
 outcome:=public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','rollback-test-card');
 if outcome <> 'conflict' then raise exception 'UUID mismatch accepted'; end if;
 outcome:=public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','delete-test-card');
 if outcome <> 'accepted' then raise exception 'second delete failed'; end if;
 if (select deleted_at from public.cards where workspace_id='61000000-0000-4000-8000-000000000001' and id='delete-test-card') is distinct from original_deleted then
  raise exception 'second delete changed tombstone'; end if;
 begin
  perform public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','delete-test-card','title','late edit');
  raise exception 'late edit accepted' using errcode='22000';
 exception when no_data_found then null; end;
 begin
  perform public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','missing-card');
  raise exception 'missing card accepted' using errcode='22000';
 exception when no_data_found then null; end;
 begin
  perform public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000007','foreign-only-card');
  raise exception 'foreign card accepted' using errcode='22000';
 exception when no_data_found then null; end;
 begin
  perform public.y01_delete_card('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000005','delete-test-card');
  raise exception 'foreign workspace accepted' using errcode='22000';
 exception when insufficient_privilege then null; end;
 begin
  perform public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','rollback-test-card');
  raise exception 'injected rollback after update' using errcode='ZX001';
 exception when sqlstate 'ZX001' then null; end;
 if not exists(select 1 from public.cards where workspace_id='61000000-0000-4000-8000-000000000001' and id='rollback-test-card' and deleted_at is null) then
  raise exception 'injected error did not restore card'; end if;
end $$;
reset role;
do $$ begin
 if exists(select 1 from assister_private.y01_operation_receipts where operation_id in ('71000000-0000-4000-8000-000000000003','71000000-0000-4000-8000-000000000004','71000000-0000-4000-8000-000000000005','71000000-0000-4000-8000-000000000006','71000000-0000-4000-8000-000000000007')) then
  raise exception 'failed operation retained receipt'; end if;
 if not exists(select 1 from public.cards where workspace_id='62000000-0000-4000-8000-000000000002' and id='delete-test-card' and title='B untouched' and deleted_at is null) then
  raise exception 'foreign card changed'; end if;
 if has_function_privilege('anon','public.y01_delete_card(uuid,uuid,text)','execute') then raise exception 'anon may execute'; end if;
end $$;
rollback;
select 'Y01_CARD_DELETE_TRANSACTION_OK' as result;

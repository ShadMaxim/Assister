begin;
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
 -- Serialize participating operations on this workspace before receipts and data.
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

-- Y01 draft only; requires y01-card-text-draft.sql. Not a migration; do not deploy.
-- The date and time are a single operation to avoid an invalid intermediate state.
create function assister_private.y01_set_card_deadline(
 p_workspace uuid, p_operation uuid, p_card text, p_date date, p_time time
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or (p_date is null and p_time is not null) then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','set_deadline','date',p_date,'time',p_time);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 update public.cards set deadline=case when p_date is null then null else to_char(p_date,'YYYY-MM-DD') end,
 deadline_time=case when p_time is null then null else to_char(p_time,'HH24:MI:SS.US') end,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,time) from public, anon, authenticated;
grant execute on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,time) to authenticated;
create function public.y01_set_card_deadline(p_workspace uuid,p_operation uuid,p_card text,p_date date,p_time time)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_deadline(p_workspace,p_operation,p_card,p_date,p_time);
$$;
revoke all on function public.y01_set_card_deadline(uuid,uuid,text,date,time) from public, anon, authenticated;
grant execute on function public.y01_set_card_deadline(uuid,uuid,text,date,time) to authenticated;

-- Y01 draft only; requires y01-card-text-draft.sql. Not a migration; do not deploy.
create function assister_private.y01_set_card_status(
 p_workspace uuid, p_operation uuid, p_card text, p_done boolean, p_done_at bigint
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_done is null or (p_done and p_done_at is null) or (not p_done and p_done_at is not null) then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','set_status','done',p_done,'done_at',p_done_at);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 update public.cards set is_done=p_done, done_at=p_done_at,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null and archived_week_start is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_set_card_status(uuid,uuid,text,boolean,bigint) from public, anon, authenticated;
grant execute on function assister_private.y01_set_card_status(uuid,uuid,text,boolean,bigint) to authenticated;
create function public.y01_set_card_status(p_workspace uuid,p_operation uuid,p_card text,p_done boolean,p_done_at bigint)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_status(p_workspace,p_operation,p_card,p_done,p_done_at);
$$;
revoke all on function public.y01_set_card_status(uuid,uuid,text,boolean,bigint) from public, anon, authenticated;
grant execute on function public.y01_set_card_status(uuid,uuid,text,boolean,bigint) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at)
values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','y01-test-card','before','','a',false,0,0,0);

set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; begin
 outcome:=public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','title','after');
 if outcome <> 'accepted' then raise exception 'first operation failed'; end if;
 outcome:=public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','title','after');
 if outcome <> 'accepted' then raise exception 'retry failed'; end if;
 outcome:=public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','title','different');
 if outcome <> 'conflict' then raise exception 'mismatch accepted'; end if;
 begin
  perform public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','missing-card','title','title');
  raise exception 'missing object accepted' using errcode='22000';
 exception when no_data_found then null; end;
 outcome:=public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','y01-test-card','description','details');
 if outcome <> 'accepted' then raise exception 'description failed'; end if;
 if (select description from public.cards where id='y01-test-card' and workspace_id='61000000-0000-4000-8000-000000000001') <> 'details' then raise exception 'description mismatch'; end if;
 begin
  perform public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000005','y01-test-card',null,'x');
  raise exception 'null field accepted' using errcode='22000';
 exception when invalid_parameter_value then null; end;
 outcome:=public.y01_set_card_deadline('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','y01-test-card','2026-12-10','10:30');
 if outcome <> 'accepted' then raise exception 'deadline failed'; end if;
 outcome:=public.y01_set_card_deadline('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','y01-test-card','2026-12-10','10:30');
 if outcome <> 'accepted' then raise exception 'deadline retry failed'; end if;
 outcome:=public.y01_set_card_deadline('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','y01-test-card','2026-12-11','10:30');
 if outcome <> 'conflict' then raise exception 'deadline conflict failed'; end if;
 if not exists(select 1 from public.cards where id='y01-test-card' and workspace_id='61000000-0000-4000-8000-000000000001' and deadline='2026-12-10' and deadline_time::time='10:30'::time) then raise exception 'deadline mismatch'; end if;
 begin
  perform public.y01_set_card_deadline('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000007','y01-test-card',null,'10:30');
  raise exception 'time without date accepted' using errcode='22000';
 exception when invalid_parameter_value then null; end;
 outcome:=public.y01_set_card_status('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000008','y01-test-card',true,1234);
 if outcome <> 'accepted' then raise exception 'status failed'; end if;
 outcome:=public.y01_set_card_status('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000008','y01-test-card',true,1234);
 if outcome <> 'accepted' then raise exception 'status retry failed'; end if;
 outcome:=public.y01_set_card_status('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000008','y01-test-card',false,null);
 if outcome <> 'conflict' then raise exception 'status conflict failed'; end if;
 if not exists(select 1 from public.cards where id='y01-test-card' and workspace_id='61000000-0000-4000-8000-000000000001' and is_done and done_at=1234) then raise exception 'status mismatch'; end if;
 begin
  perform public.y01_set_card_status('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','y01-test-card',true,null);
  raise exception 'done without time accepted' using errcode='22000';
 exception when invalid_parameter_value then null; end;
 if (select title from public.cards where id='y01-test-card' and workspace_id='61000000-0000-4000-8000-000000000001') <> 'after' then raise exception 'wrong title'; end if;
end $$;
select set_config('request.jwt.claim.sub','52000000-0000-4000-8000-000000000002',true);
do $$ begin
 begin
  perform public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','y01-test-card','title','stolen');
  raise exception 'foreign workspace accepted' using errcode='22000';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
do $$ begin
 if (select count(*) from assister_private.y01_operation_receipts where operation_id='71000000-0000-4000-8000-000000000002') <> 0 then raise exception 'failed operation persisted'; end if;
end $$;
rollback;
select 'Y01_CARD_STATUS_TRANSACTION_OK' as result;

-- All changes below are rolled back; never a migration.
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

-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
-- Covers basic cards only; recurring cards and existing-data import need separate work.
create function assister_private.y01_create_card(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_title text,
 p_sort text, p_source text, p_created bigint, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
 v_project text; v_now bigint;
begin
 -- Serialize participating operations for this workspace before touching receipts or data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or length(p_card)=0 or length(p_card)>512
    or (p_column is not null and (length(p_column)=0 or length(p_column)>512))
    or p_title is null or length(trim(p_title))=0 or length(p_title)>10000
    or p_sort is null or length(p_sort)=0 or length(p_sort)>10000
    or p_source is null or p_source not in ('manual','voice') or p_created is null or p_created<0
    or (p_date is null and p_time is not null)
    or (p_time is not null and p_time !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','create',
   'column',p_column,'title',p_title,'sort',p_sort,'source',p_source,'created_at',p_created,'date',p_date,'time',p_time);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 if p_column is not null then
  -- Same order as current move experiment; global locking order remains undecided.
  select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid
   and id=p_column and deleted_at is null for update;
  if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
  perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project
   and deleted_at is null and archived_at is null for update;
  if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,done_at,
  deadline,deadline_time,carry_count,archived_week_start,created_at,updated_at,deleted_at,source)
 values(p_workspace,v_uid,p_card,p_column,p_title,'',p_sort,false,null,
  case when p_date is null then null else to_char(p_date,'YYYY-MM-DD') end,p_time,0,null,p_created,v_now,null,p_source)
 on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) from public, anon, authenticated;
grant execute on function assister_private.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) to authenticated;
create function public.y01_create_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_title text,p_sort text,p_source text,p_created bigint,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_create_card(p_workspace,p_operation,p_card,p_column,p_title,p_sort,p_source,p_created,p_date,p_time);
$$;
revoke all on function public.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) from public, anon, authenticated;
grant execute on function public.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project-a','A','a',false,1,1),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','project-b','B','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','column-b','project-b','B','custom','a',1,1);
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ begin
 begin
  perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','card-a','column-a','Title','a','manual',1,null,null);
  raise exception 'missing dependency accepted' using errcode='22000';
 exception when no_data_found then null; end;
 begin
  perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','card-a','column-b','Title','a','manual',1,null,null);
  raise exception 'foreign destination accepted' using errcode='22000';
 exception when no_data_found then null; end;
end $$;
reset role;
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at)
 values('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','column-a','project-a','A','custom','a',1,1);
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; begin
 outcome:=public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','card-a','column-a','Title','a','manual',1,null,null);
 if outcome <> 'accepted' then raise exception 'retry after dependency failed'; end if;
 outcome:=public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','card-a','column-a','Title','a','manual',1,null,null);
 if outcome <> 'accepted' then raise exception 'same operation retry failed'; end if;
 outcome:=public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','card-a','column-a','Different','a','manual',1,null,null);
 if outcome <> 'conflict' then raise exception 'UUID mismatch accepted'; end if;
 begin
  perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','card-a',null,'Overwrite','a','manual',1,null,null);
  raise exception 'existing id accepted' using errcode='22000';
 exception when no_data_found then null; end;
 outcome:=public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','inbox-card',null,'Inbox','b','voice',2,'2026-12-10','10:11:12.123456789');
 if outcome <> 'accepted' then raise exception 'inbox create failed'; end if;
 if not exists(select 1 from public.cards where workspace_id='61000000-0000-4000-8000-000000000001' and id='inbox-card' and column_id is null and deadline_time='10:11:12.123456789' and source='voice') then raise exception 'inbox values lost'; end if;
 begin
  perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000005','bad-time',null,'Bad','c','manual',3,null,'10:00');
  raise exception 'time without date accepted' using errcode='22000';
 exception when invalid_parameter_value then null; end;
 begin
  perform public.y01_create_card('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000006','cross-owner','column-b','Foreign','a','manual',1,null,null);
  raise exception 'foreign workspace accepted' using errcode='22000';
 exception when insufficient_privilege then null; end;
 begin
  perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000007','rollback-card',null,'Rollback','a','manual',1,null,null);
  raise exception 'injected rollback after insert' using errcode='ZX001';
 exception when sqlstate 'ZX001' then null; end;
 if exists(select 1 from public.cards where workspace_id='61000000-0000-4000-8000-000000000001' and id='rollback-card') then raise exception 'injected error did not restore card'; end if;
 update public.cards set deleted_at=123 where workspace_id='61000000-0000-4000-8000-000000000001' and id='card-a';
 begin
  perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000008','card-a',null,'Revive','a','manual',1,null,null);
  raise exception 'deleted card recreated' using errcode='22000';
 exception when no_data_found then null; end;
 update public.projects set archived_at=123 where workspace_id='61000000-0000-4000-8000-000000000001' and id='project-a';
 begin
  perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','archived-card','column-a','Archived','a','manual',1,null,null);
  raise exception 'archived destination accepted' using errcode='22000';
 exception when no_data_found then null; end;
end $$;
reset role;
do $$ begin
 if exists(select 1 from assister_private.y01_operation_receipts where operation_id in ('71000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000003','71000000-0000-4000-8000-000000000005','71000000-0000-4000-8000-000000000006','71000000-0000-4000-8000-000000000007','71000000-0000-4000-8000-000000000008','71000000-0000-4000-8000-000000000009')) then raise exception 'failed receipt retained'; end if;
 if (select count(*) from public.cards where workspace_id='61000000-0000-4000-8000-000000000001' and id='card-a' and title='Title') <> 1 then raise exception 'duplicate or overwrite'; end if;
 if has_function_privilege('anon','public.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text)','execute') then raise exception 'anon may execute'; end if;
end $$;
rollback;
select 'Y01_CARD_CREATE_TRANSACTION_OK' as result;

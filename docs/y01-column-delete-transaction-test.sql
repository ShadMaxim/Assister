begin;
set local lock_timeout='2s';
set local statement_timeout='15s';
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
-- The move list must contain every non-deleted card, including archived cards.
create function assister_private.y01_delete_column(p_workspace uuid,p_operation uuid,p_column text,p_target text,p_moves jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_project text; v_count integer; v_moved integer; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_column is null or length(p_column)=0 or length(p_column)>512 or p_target is null or length(p_target)=0 or length(p_target)>512 or p_moves is null or jsonb_typeof(p_moves)<>'array' then raise exception 'invalid operation' using errcode='22023'; end if;
 if jsonb_array_length(p_moves)>10000 or exists(select 1 from jsonb_array_elements(p_moves) x where jsonb_typeof(x)<>'object' or jsonb_typeof(x->'id') is distinct from 'string' or jsonb_typeof(x->'sort_key') is distinct from 'string' or length(x->>'id') not between 1 and 512 or length(trim(x->>'sort_key'))=0 or length(x->>'sort_key')>10000 or (x - 'id' - 'sort_key') <> '{}'::jsonb) or (select count(distinct x->>'id') from jsonb_array_elements(p_moves) x) <> jsonb_array_length(p_moves) then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','column','id',p_column,'action','delete','target',p_target,'moves',p_moves);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=p_column and kind='custom' and deleted_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=p_target and project_id=v_project and kind='later' and deleted_at is null for update;
 if not found or (select count(*) from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and project_id=v_project and kind='later' and deleted_at is null)<>1 then raise exception 'object unavailable' using errcode='P0002'; end if;
 select count(*) into v_count from public.cards where workspace_id=p_workspace and owner_id=v_uid and column_id=p_column and deleted_at is null;
 if v_count<>jsonb_array_length(p_moves) then raise exception 'card list changed' using errcode='P0002'; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 update public.cards c set column_id=p_target,sort_key=x.item->>'sort_key',updated_at=v_now from jsonb_array_elements(p_moves) x(item) where c.workspace_id=p_workspace and c.owner_id=v_uid and c.column_id=p_column and c.deleted_at is null and c.id=x.item->>'id';
 get diagnostics v_moved = row_count;
 if v_moved<>v_count then raise exception 'card list changed' using errcode='P0002'; end if;
 update public.board_columns set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_column;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_delete_column(uuid,uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function assister_private.y01_delete_column(uuid,uuid,text,text,jsonb) to authenticated;
create function public.y01_delete_column(p_workspace uuid,p_operation uuid,p_column text,p_target text,p_moves jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_delete_column(p_workspace,p_operation,p_column,p_target,p_moves); $$;
revoke all on function public.y01_delete_column(uuid,uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function public.y01_delete_column(uuid,uuid,text,text,jsonb) to authenticated;


insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project-a','A','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','custom-a','project-a','Custom','custom','a',1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','later-a','project-a','Later','later','b',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,archived_week_start,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card-1','custom-a','One','','a',false,0,null,1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card-2','custom-a','Two','','b',false,0,'2026-01-05',1,1);
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; moves jsonb := '[{"id":"card-1","sort_key":"x"},{"id":"card-2","sort_key":"y"}]'; begin
 begin perform public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','custom-a','later-a','[{"id":"card-1","sort_key":"x"}]'); raise exception 'partial accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','custom-a','later-a','[{"id":"card-1","sort_key":"x"},{"id":"missing","sort_key":"y"}]'); raise exception 'missing accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','custom-a','later-a','[{"id":"card-1","sort_key":"x"},{"id":"card-1","sort_key":"y"}]'); raise exception 'duplicate accepted' using errcode='22000'; exception when invalid_parameter_value then null; end;
 begin perform public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','custom-a','missing',moves); raise exception 'target accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_delete_column('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000005','custom-a','later-a',moves); raise exception 'foreign accepted' using errcode='22000'; exception when insufficient_privilege then null; end;
 update public.projects set archived_at=123 where workspace_id='61000000-0000-4000-8000-000000000001' and id='project-a';
 begin perform public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000007','custom-a','later-a',moves); raise exception 'archived project accepted' using errcode='22000'; exception when no_data_found then null; end;
 update public.projects set archived_at=null where workspace_id='61000000-0000-4000-8000-000000000001' and id='project-a';
 begin perform public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000008','later-a','later-a','[]'); raise exception 'system column accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','custom-a','later-a',moves); raise exception 'injected' using errcode='ZX001'; exception when sqlstate 'ZX001' then null; end;
 if (select count(*) from public.cards where column_id='custom-a' and deleted_at is null)<>2 or not exists(select 1 from public.board_columns where id='custom-a' and deleted_at is null) then raise exception 'failed operation changed data'; end if;
 outcome:=public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','custom-a','later-a',moves); if outcome<>'accepted' then raise exception 'delete'; end if;
 outcome:=public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','custom-a','later-a',moves); if outcome<>'accepted' then raise exception 'retry'; end if;
 outcome:=public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','custom-a','later-a','[]'); if outcome<>'conflict' then raise exception 'conflict'; end if;
 if not exists(select 1 from public.board_columns where id='custom-a' and deleted_at is not null) or not exists(select 1 from public.cards where id='card-1' and column_id='later-a' and sort_key='x') or not exists(select 1 from public.cards where id='card-2' and column_id='later-a' and sort_key='y' and archived_week_start='2026-01-05') then raise exception 'incorrect result'; end if;
end $$;
reset role;
do $$ begin if (select count(*) from assister_private.y01_operation_receipts)<>1 then raise exception 'failed receipts'; end if; if has_function_privilege('anon','public.y01_delete_column(uuid,uuid,text,text,jsonb)','execute') then raise exception 'anon'; end if; end $$;
rollback;
select 'Y01_COLUMN_DELETE_TRANSACTION_OK' as result;

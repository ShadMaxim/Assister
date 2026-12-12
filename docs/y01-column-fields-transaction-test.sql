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
create function assister_private.y01_set_column_field(p_workspace uuid,p_operation uuid,p_column text,p_field text,p_value text)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_project text; v_kind text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_column is null or length(p_column)=0 or length(p_column)>512 or p_field is null or p_field not in ('title','sort_key') or p_value is null or length(trim(p_value))=0 or length(p_value)>10000 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','column','id',p_column,'action','set','field',p_field,'value',p_value);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 select project_id,kind into v_project,v_kind from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=p_column and deleted_at is null for update;
 if not found or (p_field='sort_key' and v_kind<>'custom') then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 update public.board_columns set title=case when p_field='title' then p_value else title end,sort_key=case when p_field='sort_key' then p_value else sort_key end,updated_at=(extract(epoch from statement_timestamp())*1000)::bigint where workspace_id=p_workspace and owner_id=v_uid and id=p_column;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_set_column_field(uuid,uuid,text,text,text) from public,anon,authenticated;
grant execute on function assister_private.y01_set_column_field(uuid,uuid,text,text,text) to authenticated;
create function public.y01_set_column_field(p_workspace uuid,p_operation uuid,p_column text,p_field text,p_value text) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_column_field(p_workspace,p_operation,p_column,p_field,p_value); $$;
revoke all on function public.y01_set_column_field(uuid,uuid,text,text,text) from public,anon,authenticated;
grant execute on function public.y01_set_column_field(uuid,uuid,text,text,text) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project-a','A','a',false,1,1),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','project-b','B','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','column-b','project-b','B','custom','a',1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','custom-a','project-a','Custom','custom','a',1,1),('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','week-a','project-a','Week','current_week','b',1,1);
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; begin
 outcome:=public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','custom-a','title','Renamed'); if outcome <> 'accepted' then raise exception 'rename'; end if;
 outcome:=public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','custom-a','title','Renamed'); if outcome <> 'accepted' then raise exception 'retry'; end if;
 outcome:=public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','custom-a','title','Different'); if outcome <> 'conflict' then raise exception 'conflict'; end if;
 outcome:=public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','custom-a','sort_key','z'); if outcome <> 'accepted' then raise exception 'sort'; end if;
 outcome:=public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','week-a','title','Week renamed'); if outcome <> 'accepted' then raise exception 'system title'; end if;
 begin perform public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','week-a','sort_key','z'); raise exception 'system sort accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_set_column_field('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000005','column-b','title','Foreign'); raise exception 'foreign accepted' using errcode='22000'; exception when insufficient_privilege then null; end;
 begin perform public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','custom-a','title','Rolled back'); raise exception 'injected' using errcode='ZX001'; exception when sqlstate 'ZX001' then null; end;
 if not exists(select 1 from public.board_columns where workspace_id='61000000-0000-4000-8000-000000000001' and id='custom-a' and title='Renamed' and sort_key='z') then raise exception 'incorrect values'; end if;
 update public.projects set archived_at=123 where workspace_id='61000000-0000-4000-8000-000000000001' and id='project-a';
 begin perform public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000007','custom-a','title','Archived'); raise exception 'archived accepted' using errcode='22000'; exception when no_data_found then null; end;
end $$;
reset role;
do $$ begin if exists(select 1 from assister_private.y01_operation_receipts where operation_id in ('71000000-0000-4000-8000-000000000004','71000000-0000-4000-8000-000000000005','71000000-0000-4000-8000-000000000006','71000000-0000-4000-8000-000000000007')) then raise exception 'failed receipt'; end if; if has_function_privilege('anon','public.y01_set_column_field(uuid,uuid,text,text,text)','execute') then raise exception 'anon'; end if; end $$;
rollback;
select 'Y01_COLUMN_FIELDS_TRANSACTION_OK' as result;

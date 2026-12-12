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
create function assister_private.y01_create_comment(p_workspace uuid,p_operation uuid,p_id text,p_card text,p_text text,p_created bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_column text; v_project text; v_now bigint;
begin
 -- Serialize participating operations for this workspace before touching receipts or data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_card is null or length(p_card)=0 or length(p_card)>512 or p_text is null or length(trim(p_text))=0 or length(p_text)>10000 or p_created is null or p_created<0 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','comment','id',p_id,'action','create','card',p_card,'text',p_text,'created_at',p_created);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if; return v_outcome;
 end if;
 select column_id into v_column from public.cards where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null and archived_week_start is null for update;
 if not found or v_column is null then raise exception 'object unavailable' using errcode='P0002'; end if;
 select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=v_column and deleted_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.card_comments(workspace_id,owner_id,id,card_id,text,author_id,created_at,updated_at) values(p_workspace,v_uid,p_id,p_card,p_text,'local',p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_create_comment(uuid,uuid,text,text,text,bigint) from public,anon,authenticated;
grant execute on function assister_private.y01_create_comment(uuid,uuid,text,text,text,bigint) to authenticated;
create function public.y01_create_comment(p_workspace uuid,p_operation uuid,p_id text,p_card text,p_text text,p_created bigint) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_create_comment(p_workspace,p_operation,p_id,p_card,p_text,p_created); $$;
revoke all on function public.y01_create_comment(uuid,uuid,text,text,text,bigint) from public,anon,authenticated;
grant execute on function public.y01_create_comment(uuid,uuid,text,text,text,bigint) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project-a','A','a',false,1,1),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','project-b','B','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','column-b','project-b','B','custom','a',1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','column-a','project-a','A','custom','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card-a','column-a','A','','a',false,0,1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','foreign-card','column-b','B','','a',false,0,1,1);
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; begin
 outcome:=public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','comment-a','card-a','hello',1);
 if outcome <> 'accepted' then raise exception 'create failed'; end if;
 outcome:=public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','comment-a','card-a','hello',1);
 if outcome <> 'accepted' then raise exception 'retry failed'; end if;
 outcome:=public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','comment-a','card-a','changed',1);
 if outcome <> 'conflict' then raise exception 'conflict failed'; end if;
 begin
  perform public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','comment-b','missing','hello',1);
  raise exception 'missing accepted' using errcode='22000';
 exception when no_data_found then null; end;
 begin
  perform public.y01_create_comment('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000004','foreign-comment','foreign-card','no',1);
  raise exception 'foreign workspace accepted' using errcode='22000';
 exception when insufficient_privilege then null; end;
 begin
  perform public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000005','foreign-comment','foreign-card','no',1);
  raise exception 'foreign card accepted' using errcode='22000';
 exception when no_data_found then null; end;
 begin
  perform public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','rollback-comment','card-a','rollback',1);
  raise exception 'injected' using errcode='ZX001';
 exception when sqlstate 'ZX001' then null; end;
 if exists(select 1 from public.card_comments where workspace_id='61000000-0000-4000-8000-000000000001' and id='rollback-comment') then raise exception 'comment not rolled back'; end if;
 update public.cards set archived_week_start='2026-12-07' where workspace_id='61000000-0000-4000-8000-000000000001' and id='card-a';
 begin
  perform public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000007','archived-comment','card-a','no',1);
  raise exception 'archived accepted' using errcode='22000';
 exception when no_data_found then null; end;
 update public.cards set archived_week_start=null where workspace_id='61000000-0000-4000-8000-000000000001' and id='card-a';
 update public.cards set deleted_at=123 where workspace_id='61000000-0000-4000-8000-000000000001' and id='card-a';
 begin
  perform public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','comment-c','card-a','late',1);
  raise exception 'deleted accepted' using errcode='22000';
 exception when no_data_found then null; end;
end $$;
reset role;
do $$ begin
 if (select count(*) from public.card_comments where workspace_id='61000000-0000-4000-8000-000000000001') <> 1 then raise exception 'comment count'; end if;
 if exists(select 1 from assister_private.y01_operation_receipts where operation_id in ('71000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000003','71000000-0000-4000-8000-000000000004','71000000-0000-4000-8000-000000000005','71000000-0000-4000-8000-000000000006','71000000-0000-4000-8000-000000000007')) then raise exception 'failed receipt'; end if;
 if has_function_privilege('anon','public.y01_create_comment(uuid,uuid,text,text,text,bigint)','execute') then raise exception 'anon'; end if;
end $$;
rollback;
select 'Y01_COMMENT_CREATE_TRANSACTION_OK' as result;

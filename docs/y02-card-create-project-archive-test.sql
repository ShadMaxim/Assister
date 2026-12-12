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

-- Y02 experimental revision log. NOT a migration; Y01 handlers do not call it yet.
-- Each accepted Y01 transaction must append all of its changes BEFORE committing.
create schema if not exists assister_private;
create table assister_private.y02_revision_heads (
 owner_id uuid primary key references auth.users(id) on delete cascade,
 last_revision bigint not null check (last_revision >= 0),
 min_after_revision bigint not null default 0 check (min_after_revision >= 0 and min_after_revision <= last_revision)
);
create table assister_private.y02_revision_events (
 owner_id uuid not null references auth.users(id) on delete cascade,
 revision bigint not null check (revision > 0),
 workspace_id uuid not null,
 operation_id uuid not null,
 event_index integer not null check (event_index >= 0),
 event_count integer not null check (event_count > 0 and event_index < event_count),
 entity_type text not null,
 entity_id text not null,
 action text not null check (action in ('upsert','delete')),
 data jsonb,
 primary key (owner_id,revision),
 unique (owner_id,operation_id,event_index)
);
alter table assister_private.y02_revision_heads enable row level security;
alter table assister_private.y02_revision_events enable row level security;
revoke all on assister_private.y02_revision_heads, assister_private.y02_revision_events from public,anon,authenticated;

-- Only called by a privileged Y01 handler after receipt deduplication.
-- The counter update locks the account until the surrounding transaction commits/rolls back.
create function assister_private.y02_append_changes(p_workspace uuid,p_operation uuid,p_changes jsonb)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_count integer; v_last bigint;
begin
 if v_uid is null or not exists(select 1 from public.workspaces w where w.id=p_workspace and w.owner_id=v_uid) then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_changes is null or jsonb_typeof(p_changes)<>'array' then raise exception 'invalid changes' using errcode='22023'; end if;
 v_count:=jsonb_array_length(p_changes);
 if v_count < 1 or v_count > 10001 or exists (
  select 1 from jsonb_array_elements(p_changes) x
  where jsonb_typeof(x)<>'object' or (x - 'entity_type' - 'entity_id' - 'action' - 'data')<>'{}'::jsonb
    or jsonb_typeof(x->'entity_type') is distinct from 'string' or length(x->>'entity_type') not between 1 and 100
    or jsonb_typeof(x->'entity_id') is distinct from 'string' or length(x->>'entity_id') not between 1 and 512
    or jsonb_typeof(x->'action') is distinct from 'string' or x->>'action' not in ('upsert','delete')
    or (x->>'action'='upsert' and jsonb_typeof(x->'data') is distinct from 'object')
    or (x->>'action'='delete' and x->'data' is distinct from 'null'::jsonb)
 ) then raise exception 'invalid changes' using errcode='22023'; end if;
 -- Include both UUIDs per event. Reserve margin for the client's 16 MiB group
 -- and 8 MiB HTTP page limits; a single large event cannot be split by paging.
 if octet_length(p_changes::text)::bigint + v_count::bigint * 72 > 16000000
    or exists(select 1 from jsonb_array_elements(p_changes) x where octet_length(x::text) > 7500000)
 then raise exception 'changes too large' using errcode='54000'; end if;
 insert into assister_private.y02_revision_heads as h(owner_id,last_revision) values(v_uid,v_count)
 on conflict(owner_id) do update set last_revision=h.last_revision+excluded.last_revision
 returning last_revision into v_last;
 insert into assister_private.y02_revision_events(owner_id,revision,workspace_id,operation_id,event_index,event_count,entity_type,entity_id,action,data)
 select v_uid,v_last-v_count+ordinality,p_workspace,p_operation,(ordinality-1)::integer,v_count,
  item->>'entity_type',item->>'entity_id',item->>'action',case when item->>'action'='delete' then null else item->'data' end
 from jsonb_array_elements(p_changes) with ordinality as x(item,ordinality);
 return v_last;
end $$;
revoke all on function assister_private.y02_append_changes(uuid,uuid,jsonb) from public,anon,authenticated;

create function assister_private.y02_read_changes(p_after bigint,p_limit integer)
returns table(revision bigint,workspace_id uuid,operation_id uuid,event_index integer,event_count integer,entity_type text,entity_id text,action text,data jsonb)
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_head bigint; v_floor bigint; v_next bigint;
begin
 if v_uid is null then raise exception 'forbidden' using errcode='42501'; end if;
 if p_after is null or p_after<0 or p_limit is null or p_limit<1 or p_limit>200 then raise exception 'invalid cursor' using errcode='22023'; end if;
 select h.last_revision,h.min_after_revision into v_head,v_floor from assister_private.y02_revision_heads h where h.owner_id=v_uid;
 if not found then v_head:=0; v_floor:=0; end if;
 if p_after<v_floor then raise sqlstate 'PT410' using message='revision_cursor_expired'; end if;
 if p_after>v_head then raise sqlstate 'PT409' using message='revision_cursor_ahead'; end if;
 if p_after<v_head then
  select min(e.revision) into v_next from assister_private.y02_revision_events e where e.owner_id=v_uid and e.revision>p_after;
  if v_next is null or v_next<>p_after+1 then raise sqlstate 'PT409' using message='revision_gap'; end if;
 end if;
 return query select e.revision,e.workspace_id,e.operation_id,e.event_index,e.event_count,e.entity_type,e.entity_id,e.action,e.data
 from assister_private.y02_revision_events e where e.owner_id=v_uid and e.revision>p_after order by e.revision limit p_limit;
end $$;

revoke all on function assister_private.y02_read_changes(bigint,integer) from public,anon,authenticated;
grant usage on schema assister_private to authenticated;
grant execute on function assister_private.y02_read_changes(bigint,integer) to authenticated;
create function public.y02_read_changes(p_after bigint,p_limit integer)
returns table(revision bigint,workspace_id uuid,operation_id uuid,event_index integer,event_count integer,entity_type text,entity_id text,action text,data jsonb)
language sql stable security invoker set search_path = '' as $$ select * from assister_private.y02_read_changes(p_after,p_limit); $$;
revoke all on function public.y02_read_changes(bigint,integer) from public,anon,authenticated;
grant execute on function public.y02_read_changes(bigint,integer) to authenticated;

-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
create function assister_private.y01_set_project_archive(p_workspace uuid,p_operation uuid,p_project text,p_archived_at bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 or (p_archived_at is not null and p_archived_at<0) then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','set_archive','archived_at',p_archived_at);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if; return v_outcome;
 end if;
 update public.projects set archived_at=p_archived_at,updated_at=(extract(epoch from statement_timestamp())*1000)::bigint where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_set_project_archive(uuid,uuid,text,bigint) from public,anon,authenticated;
grant execute on function assister_private.y01_set_project_archive(uuid,uuid,text,bigint) to authenticated;
create function public.y01_set_project_archive(p_workspace uuid,p_operation uuid,p_project text,p_archived_at bigint) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_project_archive(p_workspace,p_operation,p_project,p_archived_at); $$;
revoke all on function public.y01_set_project_archive(uuid,uuid,text,bigint) from public,anon,authenticated;
grant execute on function public.y01_set_project_archive(uuid,uuid,text,bigint) to authenticated;

create or replace function assister_private.y01_create_card(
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.cards t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_card));
 return 'accepted';
end;
$$;

create or replace function assister_private.y01_set_project_archive(p_workspace uuid,p_operation uuid,p_project text,p_archived_at bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 or (p_archived_at is not null and p_archived_at<0) then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','set_archive','archived_at',p_archived_at);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if; return v_outcome;
 end if;
 update public.projects set archived_at=p_archived_at,updated_at=(extract(epoch from statement_timestamp())*1000)::bigint where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','project','entity_id',p_project,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.projects t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_project));
 return 'accepted';
end $$;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project-a','A','a',false,1,1),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','project-b','B','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002','column-b','project-b','B','custom','a',1,1);
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
select assister_private.y02_append_changes('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000012','[{"entity_type":"test","entity_id":"reserved","action":"delete","data":null}]');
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
 begin perform public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000012','journal-fail',null,'Fail','a','manual',1,null,null); raise exception 'collision accepted' using errcode='22000'; exception when unique_violation then null; end;
 if exists(select 1 from public.cards where id='journal-fail') then raise exception 'journal rollback failed'; end if;
 outcome:=public.y01_set_project_archive('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000010','project-a',123); if outcome<>'accepted' then raise exception 'archive'; end if;
 outcome:=public.y01_set_project_archive('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000010','project-a',123); if outcome<>'accepted' then raise exception 'archive retry'; end if;
 outcome:=public.y01_set_project_archive('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000011','project-a',null); if outcome<>'accepted' then raise exception 'restore'; end if;
 if not exists(select 1 from public.y02_read_changes(1,1) where revision=2 and entity_type='card' and data->>'id'='card-a' and data->>'column_id'='column-a') then raise exception 'card event'; end if;
 if not exists(select 1 from public.y02_read_changes(2,1) where revision=3 and data->>'id'='inbox-card' and data->>'deadline_time'='10:11:12.123456789') then raise exception 'inbox event'; end if;
 if not exists(select 1 from public.y02_read_changes(3,1) where revision=4 and entity_type='project' and (data->>'archived_at')::bigint=123) then raise exception 'archive event'; end if;
 if not exists(select 1 from public.y02_read_changes(4,1) where revision=5 and data->>'id'='project-a' and data->'archived_at'='null'::jsonb) then raise exception 'restore event'; end if;
 if exists(select 1 from public.y02_read_changes(5,200)) then raise exception 'extra revision'; end if;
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
select 'Y02_CARD_CREATE_ARCHIVE_TRANSACTION_OK' as result;

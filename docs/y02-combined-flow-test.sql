begin;
set local lock_timeout='2s';
set local statement_timeout='30s';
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
create function assister_private.y01_create_project(p_workspace uuid,p_operation uuid,p_id text,p_name text,p_sort text,p_color text,p_pinned boolean,p_created bigint,p_columns jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_column jsonb; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_name is null or length(trim(p_name))=0 or length(p_name)>10000 or p_sort is null or length(p_sort)=0 or length(p_sort)>10000 or p_color is null or p_color not in ('green','blue','yellow','pink','violet','teal') or p_pinned is null or p_created is null or p_created<0 or p_columns is null or jsonb_typeof(p_columns)<>'array' then raise exception 'invalid operation' using errcode='22023'; end if;
 if jsonb_array_length(p_columns)<>3 then raise exception 'invalid operation' using errcode='22023'; end if;
 if exists(select 1 from jsonb_array_elements(p_columns) c where jsonb_typeof(c)<>'object' or jsonb_typeof(c->'id') is distinct from 'string' or jsonb_typeof(c->'title') is distinct from 'string' or jsonb_typeof(c->'kind') is distinct from 'string' or jsonb_typeof(c->'sort_key') is distinct from 'string' or length(c->>'id') not between 1 and 512 or length(trim(c->>'title')) not between 1 and 10000 or length(c->>'sort_key') not between 1 and 10000 or c->>'kind' not in ('current_week','next_week','later')) then raise exception 'invalid operation' using errcode='22023'; end if;
 if (select count(distinct c->>'id') from jsonb_array_elements(p_columns) c)<>3 or (select count(distinct c->>'kind') from jsonb_array_elements(p_columns) c)<>3 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','project','id',p_id,'action','create','name',p_name,'sort',p_sort,'color',p_color,'pinned',p_pinned,'created_at',p_created,'columns',p_columns);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,color,created_at,updated_at) values(p_workspace,v_uid,p_id,p_name,p_sort,p_pinned,p_color,p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 for v_column in select value from jsonb_array_elements(p_columns) loop
  insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values(p_workspace,v_uid,v_column->>'id',p_id,v_column->>'title',v_column->>'kind',v_column->>'sort_key',p_created,v_now) on conflict(workspace_id,id) do nothing;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 end loop;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) from public,anon,authenticated;
grant execute on function assister_private.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) to authenticated;
create function public.y01_create_project(p_workspace uuid,p_operation uuid,p_id text,p_name text,p_sort text,p_color text,p_pinned boolean,p_created bigint,p_columns jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_create_project(p_workspace,p_operation,p_id,p_name,p_sort,p_color,p_pinned,p_created,p_columns); $$;
revoke all on function public.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) from public,anon,authenticated;
grant execute on function public.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) to authenticated;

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

-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
create function assister_private.y01_create_column(p_workspace uuid,p_operation uuid,p_id text,p_project text,p_title text,p_sort text,p_created bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_project is null or length(p_project)=0 or length(p_project)>512 or p_title is null or length(trim(p_title))=0 or length(p_title)>10000 or p_sort is null or length(trim(p_sort))=0 or length(p_sort)>10000 or p_created is null or p_created<0 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','column','id',p_id,'action','create','project',p_project,'title',p_title,'sort',p_sort,'created_at',p_created);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values(p_workspace,v_uid,p_id,p_project,p_title,'custom',p_sort,p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_create_column(uuid,uuid,text,text,text,text,bigint) from public,anon,authenticated;
grant execute on function assister_private.y01_create_column(uuid,uuid,text,text,text,text,bigint) to authenticated;
create function public.y01_create_column(p_workspace uuid,p_operation uuid,p_id text,p_project text,p_title text,p_sort text,p_created bigint) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_create_column(p_workspace,p_operation,p_id,p_project,p_title,p_sort,p_created); $$;
revoke all on function public.y01_create_column(uuid,uuid,text,text,text,text,bigint) from public,anon,authenticated;
grant execute on function public.y01_create_column(uuid,uuid,text,text,text,text,bigint) to authenticated;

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

-- Y01 draft only; requires y01-card-text-draft.sql. Not a migration; do not deploy.
-- The date and time are a single operation to avoid an invalid intermediate state.
create function assister_private.y01_set_card_deadline(
 p_workspace uuid, p_operation uuid, p_card text, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or (p_date is null and p_time is not null) or
    (p_time is not null and p_time !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then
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
 deadline_time=p_time,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null and archived_week_start is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,text) from public, anon, authenticated;
grant execute on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,text) to authenticated;
create function public.y01_set_card_deadline(p_workspace uuid,p_operation uuid,p_card text,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_deadline(p_workspace,p_operation,p_card,p_date,p_time);
$$;
revoke all on function public.y01_set_card_deadline(uuid,uuid,text,date,text) from public, anon, authenticated;
grant execute on function public.y01_set_card_deadline(uuid,uuid,text,date,text) to authenticated;

-- Y01 draft only; requires y01-card-text-draft.sql. Not a migration; do not deploy.
create function assister_private.y01_move_card(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_sort text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_source text; v_project text; v_target_project text;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_column is null or p_sort is null or length(p_sort)=0 or length(p_sort)>10000 then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','move','column',p_column,'sort',p_sort);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 -- Lock the card and the relevant columns before checking their state.
 select column_id into v_source from public.cards
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card
   and deleted_at is null and archived_week_start is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 -- A board move stays in the same project. Moving an inbox card is a separate action.
 if v_source is null then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id in (v_source,p_column)
 order by id for update;
 select project_id into v_project from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id=v_source and deleted_at is null;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 select project_id into v_target_project from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id=p_column and deleted_at is null;
 if not found or v_project <> v_target_project then raise exception 'destination unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project
   and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 update public.cards set column_id=p_column, sort_key=p_sort,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null and archived_week_start is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_move_card(uuid,uuid,text,text,text) from public, anon, authenticated;
grant execute on function assister_private.y01_move_card(uuid,uuid,text,text,text) to authenticated;
create function public.y01_move_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_sort text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_move_card(p_workspace,p_operation,p_card,p_column,p_sort);
$$;
revoke all on function public.y01_move_card(uuid,uuid,text,text,text) from public, anon, authenticated;
grant execute on function public.y01_move_card(uuid,uuid,text,text,text) to authenticated;

-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
create function assister_private.y01_set_project_field(p_workspace uuid,p_operation uuid,p_project text,p_field text,p_value jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 or p_field is null or p_value is null or not (
  (p_field='color' and jsonb_typeof(p_value)='string' and (p_value #>> '{}') in ('green','blue','yellow','pink','violet','teal')) or
  (p_field='is_pinned' and jsonb_typeof(p_value)='boolean')) then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','set','field',p_field,'value',p_value);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 update public.projects set color=case when p_field='color' then p_value #>> '{}' else color end,
  is_pinned=case when p_field='is_pinned' then (p_value #>> '{}')::boolean else is_pinned end,
  updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_set_project_field(uuid,uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function assister_private.y01_set_project_field(uuid,uuid,text,text,jsonb) to authenticated;
create function public.y01_set_project_field(p_workspace uuid,p_operation uuid,p_project text,p_field text,p_value jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_project_field(p_workspace,p_operation,p_project,p_field,p_value); $$;
revoke all on function public.y01_set_project_field(uuid,uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function public.y01_set_project_field(uuid,uuid,text,text,jsonb) to authenticated;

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

-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
create function assister_private.y01_delete_project(p_workspace uuid,p_operation uuid,p_project text)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','delete');
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if; return v_outcome;
 end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 update public.projects set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null and archived_at is not null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 update public.cards set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and deleted_at is null and column_id in (select id from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and project_id=p_project);
 update public.board_columns set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and project_id=p_project and deleted_at is null;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_delete_project(uuid,uuid,text) from public,anon,authenticated;
grant execute on function assister_private.y01_delete_project(uuid,uuid,text) to authenticated;
create function public.y01_delete_project(p_workspace uuid,p_operation uuid,p_project text) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_delete_project(p_workspace,p_operation,p_project); $$;
revoke all on function public.y01_delete_project(uuid,uuid,text) from public,anon,authenticated;
grant execute on function public.y01_delete_project(uuid,uuid,text) to authenticated;

-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_create_project(p_workspace uuid,p_operation uuid,p_id text,p_name text,p_sort text,p_color text,p_pinned boolean,p_created bigint,p_columns jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_column jsonb; v_now bigint; v_changes jsonb;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_name is null or length(trim(p_name))=0 or length(p_name)>10000 or p_sort is null or length(p_sort)=0 or length(p_sort)>10000 or p_color is null or p_color not in ('green','blue','yellow','pink','violet','teal') or p_pinned is null or p_created is null or p_created<0 or p_columns is null or jsonb_typeof(p_columns)<>'array' then raise exception 'invalid operation' using errcode='22023'; end if;
 if jsonb_array_length(p_columns)<>3 then raise exception 'invalid operation' using errcode='22023'; end if;
 if exists(select 1 from jsonb_array_elements(p_columns) c where jsonb_typeof(c)<>'object' or jsonb_typeof(c->'id') is distinct from 'string' or jsonb_typeof(c->'title') is distinct from 'string' or jsonb_typeof(c->'kind') is distinct from 'string' or jsonb_typeof(c->'sort_key') is distinct from 'string' or length(c->>'id') not between 1 and 512 or length(trim(c->>'title')) not between 1 and 10000 or length(c->>'sort_key') not between 1 and 10000 or c->>'kind' not in ('current_week','next_week','later')) then raise exception 'invalid operation' using errcode='22023'; end if;
 if (select count(distinct c->>'id') from jsonb_array_elements(p_columns) c)<>3 or (select count(distinct c->>'kind') from jsonb_array_elements(p_columns) c)<>3 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','project','id',p_id,'action','create','name',p_name,'sort',p_sort,'color',p_color,'pinned',p_pinned,'created_at',p_created,'columns',p_columns);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,color,created_at,updated_at) values(p_workspace,v_uid,p_id,p_name,p_sort,p_pinned,p_color,p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 for v_column in select value from jsonb_array_elements(p_columns) loop
  insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values(p_workspace,v_uid,v_column->>'id',p_id,v_column->>'title',v_column->>'kind',v_column->>'sort_key',p_created,v_now) on conflict(workspace_id,id) do nothing;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 end loop;
 select jsonb_build_array(jsonb_build_object('entity_type','project','entity_id',p_id,'action','upsert','data',to_jsonb(p)-'workspace_id'-'owner_id')) into v_changes
 from public.projects p where p.workspace_id=p_workspace and p.owner_id=v_uid and p.id=p_id;
 select v_changes || jsonb_agg(jsonb_build_object('entity_type','column','entity_id',c.id,'action','upsert','data',to_jsonb(c)-'workspace_id'-'owner_id') order by x.ordinality)
 into v_changes from jsonb_array_elements(p_columns) with ordinality x(item,ordinality)
 join public.board_columns c on c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=x.item->>'id';
 perform assister_private.y02_append_changes(p_workspace,p_operation,v_changes);
 return 'accepted';
end $$;

-- Experimental Y01/Y02 integration; NOT a migration.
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

-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_create_comment(p_workspace uuid,p_operation uuid,p_id text,p_card text,p_text text,p_created bigint)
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','comment','entity_id',p_id,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.card_comments t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_id));
 return 'accepted';
end $$;

create or replace function assister_private.y01_create_column(p_workspace uuid,p_operation uuid,p_id text,p_project text,p_title text,p_sort text,p_created bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_project is null or length(p_project)=0 or length(p_project)>512 or p_title is null or length(trim(p_title))=0 or length(p_title)>10000 or p_sort is null or length(trim(p_sort))=0 or length(p_sort)>10000 or p_created is null or p_created<0 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','column','id',p_id,'action','create','project',p_project,'title',p_title,'sort',p_sort,'created_at',p_created);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values(p_workspace,v_uid,p_id,p_project,p_title,'custom',p_sort,p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','column','entity_id',p_id,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.board_columns t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_id));
 return 'accepted';
end $$;

-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_set_card_status(
 p_workspace uuid, p_operation uuid, p_card text, p_done boolean, p_done_at bigint
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_data jsonb;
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
 update public.cards as c set is_done=p_done, done_at=p_done_at,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null and c.archived_week_start is null
 returning to_jsonb(c) - 'workspace_id' - 'owner_id' into v_data;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',v_data)));
 return 'accepted';
end;
$$;

create or replace function assister_private.y01_set_card_deadline(
 p_workspace uuid, p_operation uuid, p_card text, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_data jsonb;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or (p_date is null and p_time is not null) or
    (p_time is not null and p_time !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then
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
 update public.cards as c set deadline=case when p_date is null then null else to_char(p_date,'YYYY-MM-DD') end,
 deadline_time=p_time,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null and c.archived_week_start is null
 returning to_jsonb(c) - 'workspace_id' - 'owner_id' into v_data;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',v_data)));
 return 'accepted';
end;
$$;

-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_move_card(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_sort text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_source text; v_project text; v_target_project text; v_data jsonb;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_column is null or p_sort is null or length(p_sort)=0 or length(p_sort)>10000 then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','move','column',p_column,'sort',p_sort);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 -- Lock the card and the relevant columns before checking their state.
 select column_id into v_source from public.cards
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card
   and deleted_at is null and archived_week_start is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 -- A board move stays in the same project. Moving an inbox card is a separate action.
 if v_source is null then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id in (v_source,p_column)
 order by id for update;
 select project_id into v_project from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id=v_source and deleted_at is null;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 select project_id into v_target_project from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id=p_column and deleted_at is null;
 if not found or v_project <> v_target_project then raise exception 'destination unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project
   and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 update public.cards as c set column_id=p_column, sort_key=p_sort,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null and c.archived_week_start is null
 returning to_jsonb(c) - 'workspace_id' - 'owner_id' into v_data;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',v_data)));
 return 'accepted';
end;
$$;

-- Experimental integration; requires y01-card-text-draft.sql and y02-revision-draft.sql. NOT a migration.
create or replace function assister_private.y01_set_card_text(p_workspace uuid,p_operation uuid,p_card text,p_field text,p_value text)
returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid();
 v_request jsonb;
 v_prior jsonb;
 v_outcome text;
 v_data jsonb;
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
 update public.cards as c set title=case when p_field='title' then p_value else title end, description=case when p_field='description' then p_value else description end, updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null
 returning to_jsonb(c) - 'workspace_id' - 'owner_id' into v_data;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',v_data)));
 return 'accepted';
end;
$$;

-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_set_project_field(p_workspace uuid,p_operation uuid,p_project text,p_field text,p_value jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 or p_field is null or p_value is null or not (
  (p_field='color' and jsonb_typeof(p_value)='string' and (p_value #>> '{}') in ('green','blue','yellow','pink','violet','teal')) or
  (p_field='is_pinned' and jsonb_typeof(p_value)='boolean')) then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','set','field',p_field,'value',p_value);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 update public.projects set color=case when p_field='color' then p_value #>> '{}' else color end,
  is_pinned=case when p_field='is_pinned' then (p_value #>> '{}')::boolean else is_pinned end,
  updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','project','entity_id',p_project,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.projects t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_project));
 return 'accepted';
end $$;

create or replace function assister_private.y01_set_column_field(p_workspace uuid,p_operation uuid,p_column text,p_field text,p_value text)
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','column','entity_id',p_column,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.board_columns t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_column));
 return 'accepted';
end $$;

-- Experimental integration; requires Y01 column deletion and Y02 revision drafts. NOT a migration.
create or replace function assister_private.y01_delete_column(p_workspace uuid,p_operation uuid,p_column text,p_target text,p_moves jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_project text; v_count integer; v_moved integer; v_now bigint; v_changes jsonb;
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
 -- A single operation has one ordered group: every moved card, then the removed column.
 select coalesce(jsonb_agg(jsonb_build_object('entity_type','card','entity_id',c.id,'action','upsert','data',to_jsonb(c)-'workspace_id'-'owner_id') order by m.ordinality),'[]'::jsonb)
 into v_changes
 from jsonb_array_elements(p_moves) with ordinality as m(item,ordinality)
 join public.cards c on c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=m.item->>'id';
 v_changes:=v_changes || jsonb_build_array(jsonb_build_object('entity_type','column','entity_id',p_column,'action','delete','data',null));
 perform assister_private.y02_append_changes(p_workspace,p_operation,v_changes);
 return 'accepted';
end $$;

-- Experimental integration; requires Y01 delete and Y02 revision drafts. NOT a migration.
create or replace function assister_private.y01_delete_card(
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
  perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','delete','data',null)));
 end if;
 return 'accepted';
end;
$$;

-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_delete_project(p_workspace uuid,p_operation uuid,p_project text)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_now bigint; v_cards jsonb; v_columns jsonb;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','delete');
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if; return v_outcome;
 end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 update public.projects set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null and archived_at is not null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 with changed as (update public.cards set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and deleted_at is null and column_id in (select id from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and project_id=p_project) returning id)
 select coalesce(jsonb_agg(jsonb_build_object('entity_type','card','entity_id',id,'action','delete','data',null) order by id),'[]'::jsonb) into v_cards from changed;
 with changed as (update public.board_columns set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and project_id=p_project and deleted_at is null returning id)
 select coalesce(jsonb_agg(jsonb_build_object('entity_type','column','entity_id',id,'action','delete','data',null) order by id),'[]'::jsonb) into v_columns from changed;
 perform assister_private.y02_append_changes(p_workspace,p_operation,v_cards || v_columns || jsonb_build_array(jsonb_build_object('entity_type','project','entity_id',p_project,'action','delete','data',null)));
 return 'accepted';
end $$;


insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; cols jsonb:='[{"id":"current","title":"Current","kind":"current_week","sort_key":"a"},{"id":"next","title":"Next","kind":"next_week","sort_key":"b"},{"id":"later","title":"Later","kind":"later","sort_key":"c"}]'; begin
 outcome:=public.y01_create_project('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','project','Name','a','green',false,1,cols); if outcome<>'accepted' then raise exception 'operation 1 failed'; end if;
 outcome:=public.y01_create_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','custom','project','Custom','z',1); if outcome<>'accepted' then raise exception 'operation 2 failed'; end if;
 outcome:=public.y01_create_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','card','custom','Card','a','manual',1,null,null); if outcome<>'accepted' then raise exception 'operation 3 failed'; end if;
 outcome:=public.y01_create_comment('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','comment','card','Hello',1); if outcome<>'accepted' then raise exception 'operation 4 failed'; end if;
 outcome:=public.y01_set_card_status('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000005','card',true,123); if outcome<>'accepted' then raise exception 'operation 5 failed'; end if;
 outcome:=public.y01_set_card_deadline('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','card','2026-12-31','12:34:56.123456789'); if outcome<>'accepted' then raise exception 'operation 6 failed'; end if;
 outcome:=public.y01_move_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000007','card','later','z'); if outcome<>'accepted' then raise exception 'operation 7 failed'; end if;
 outcome:=public.y01_set_card_text('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000008','card','title','After'); if outcome<>'accepted' then raise exception 'operation 8 failed'; end if;
 outcome:=public.y01_set_project_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','project','color','"blue"'); if outcome<>'accepted' then raise exception 'operation 9 failed'; end if;
 outcome:=public.y01_set_column_field('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000010','custom','title','Renamed'); if outcome<>'accepted' then raise exception 'operation 10 failed'; end if;
 outcome:=public.y01_set_project_archive('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000011','project',123); if outcome<>'accepted' then raise exception 'operation 11 failed'; end if;
 outcome:=public.y01_set_project_archive('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000012','project',null); if outcome<>'accepted' then raise exception 'operation 12 failed'; end if;
 outcome:=public.y01_delete_column('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000013','custom','later','[]'); if outcome<>'accepted' then raise exception 'operation 13 failed'; end if;
 outcome:=public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000014','card'); if outcome<>'accepted' then raise exception 'operation 14 failed'; end if;
 outcome:=public.y01_set_project_archive('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000015','project',456); if outcome<>'accepted' then raise exception 'operation 15 failed'; end if;
 outcome:=public.y01_delete_project('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000016','project'); if outcome<>'accepted' then raise exception 'operation 16 failed'; end if;
 outcome:=public.y01_delete_card('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000014','card'); if outcome<>'accepted' then raise exception 'retry failed'; end if;
 if (select count(*) from public.y02_read_changes(0,200))<>22 then raise exception 'revision count'; end if;
 if not exists(select 1 from public.y02_read_changes(0,1) where revision=1 and event_count=4 and entity_type='project') then raise exception 'first group'; end if;
 if not exists(select 1 from public.y02_read_changes(9,1) where revision=10 and data->>'column_id'='later' and data->>'deadline_time'='12:34:56.123456789') then raise exception 'move snapshot'; end if;
 if not exists(select 1 from public.y02_read_changes(16,1) where revision=17 and action='delete' and entity_type='card' and entity_id='card') then raise exception 'delete missing'; end if;
 if not exists(select 1 from public.y02_read_changes(21,1) where revision=22 and action='delete' and entity_type='project' and entity_id='project') then raise exception 'project delete missing'; end if;
 if exists(select 1 from public.y02_read_changes(22,200)) then raise exception 'duplicate event'; end if;
end $$;
select set_config('request.jwt.claim.sub','52000000-0000-4000-8000-000000000002',true);
do $$ begin if exists(select 1 from public.y02_read_changes(0,200)) then raise exception 'foreign revisions visible'; end if; end $$;
reset role;
do $$ begin if (select count(*) from assister_private.y01_operation_receipts)<>16 then raise exception 'receipts'; end if; end $$;
rollback;
select 'Y02_COMBINED_FLOW_OK' as result;

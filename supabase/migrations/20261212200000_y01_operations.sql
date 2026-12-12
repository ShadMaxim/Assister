-- Y01: server-side acceptance of client operations, with the Y02 revision log.
--
-- Every write goes through a public.y01_* RPC (security invoker) that calls a
-- security-definer handler in assister_private. A handler:
--   1. locks the caller's workspace row first (one lock order for every handler:
--      workspace -> receipt -> data rows -> revision head of the account);
--   2. records the canonical request under (workspace_id, operation_id); a repeat
--      with the same request returns the stored outcome, a different one 'conflict';
--   3. applies the change and appends its revisions in the same transaction.
-- Errors roll everything back and leave no receipt: 42501 forbidden, 22023 invalid
-- operation, P0002 object unavailable (missing or foreign, indistinguishable; the
-- client retries the same UUID later), 54000 changes too large.
-- Direct INSERT/UPDATE/DELETE by clients is revoked at the end of this migration.
-- Protocol: docs/y01-server-operation-contract.md. Sources of the handlers are the
-- tested drafts in docs/ named next to each function.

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

grant usage on schema assister_private to authenticated;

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

-- assister_private.y01_set_card_text (source: docs/y02-card-text-integration.sql)
create function assister_private.y01_set_card_text(p_workspace uuid,p_operation uuid,p_card text,p_field text,p_value text)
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

revoke all on function assister_private.y01_set_card_text(uuid,uuid,text,text,text) from public, anon, authenticated;

grant execute on function assister_private.y01_set_card_text(uuid,uuid,text,text,text) to authenticated;

-- public.y01_set_card_text (source: docs/y01-card-text-draft.sql)
create function public.y01_set_card_text(p_workspace uuid,p_operation uuid,p_card text,p_field text,p_value text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_text(p_workspace,p_operation,p_card,p_field,p_value);
$$;

revoke all on function public.y01_set_card_text(uuid,uuid,text,text,text) from public, anon, authenticated;

grant execute on function public.y01_set_card_text(uuid,uuid,text,text,text) to authenticated;

-- assister_private.y02_append_changes (source: docs/y02-revision-draft.sql)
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

-- assister_private.y02_read_changes (source: docs/y02-revision-draft.sql)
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

grant execute on function assister_private.y02_read_changes(bigint,integer) to authenticated;

-- public.y02_read_changes (source: docs/y02-revision-draft.sql)
create function public.y02_read_changes(p_after bigint,p_limit integer)
returns table(revision bigint,workspace_id uuid,operation_id uuid,event_index integer,event_count integer,entity_type text,entity_id text,action text,data jsonb)
language sql stable security invoker set search_path = '' as $$ select * from assister_private.y02_read_changes(p_after,p_limit); $$;

revoke all on function public.y02_read_changes(bigint,integer) from public,anon,authenticated;

grant execute on function public.y02_read_changes(bigint,integer) to authenticated;

-- assister_private.y01_create_project (source: docs/y02-project-create-integration.sql)
create function assister_private.y01_create_project(p_workspace uuid,p_operation uuid,p_id text,p_name text,p_sort text,p_color text,p_pinned boolean,p_created bigint,p_columns jsonb)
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

revoke all on function assister_private.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) from public,anon,authenticated;

grant execute on function assister_private.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) to authenticated;

-- public.y01_create_project (source: docs/y01-project-create-draft.sql)
create function public.y01_create_project(p_workspace uuid,p_operation uuid,p_id text,p_name text,p_sort text,p_color text,p_pinned boolean,p_created bigint,p_columns jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_create_project(p_workspace,p_operation,p_id,p_name,p_sort,p_color,p_pinned,p_created,p_columns); $$;

revoke all on function public.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) from public,anon,authenticated;

grant execute on function public.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) to authenticated;

-- assister_private.y01_create_card (source: docs/y02-card-create-project-archive-integration.sql)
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
  -- The workspace lock taken first serializes this with every other handler.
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

revoke all on function assister_private.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) from public, anon, authenticated;

grant execute on function assister_private.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) to authenticated;

-- public.y01_create_card (source: docs/y01-card-create-draft.sql)
create function public.y01_create_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_title text,p_sort text,p_source text,p_created bigint,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_create_card(p_workspace,p_operation,p_card,p_column,p_title,p_sort,p_source,p_created,p_date,p_time);
$$;

revoke all on function public.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) from public, anon, authenticated;

grant execute on function public.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) to authenticated;

-- assister_private.y01_set_project_archive (source: docs/y02-card-create-project-archive-integration.sql)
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','project','entity_id',p_project,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.projects t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_project));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_set_project_archive(uuid,uuid,text,bigint) from public,anon,authenticated;

grant execute on function assister_private.y01_set_project_archive(uuid,uuid,text,bigint) to authenticated;

-- public.y01_set_project_archive (source: docs/y01-project-archive-draft.sql)
create function public.y01_set_project_archive(p_workspace uuid,p_operation uuid,p_project text,p_archived_at bigint) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_project_archive(p_workspace,p_operation,p_project,p_archived_at); $$;

revoke all on function public.y01_set_project_archive(uuid,uuid,text,bigint) from public,anon,authenticated;

grant execute on function public.y01_set_project_archive(uuid,uuid,text,bigint) to authenticated;

-- assister_private.y01_create_column (source: docs/y02-column-comment-create-integration.sql)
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','column','entity_id',p_id,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.board_columns t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_id));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_create_column(uuid,uuid,text,text,text,text,bigint) from public,anon,authenticated;

grant execute on function assister_private.y01_create_column(uuid,uuid,text,text,text,text,bigint) to authenticated;

-- public.y01_create_column (source: docs/y01-column-create-draft.sql)
create function public.y01_create_column(p_workspace uuid,p_operation uuid,p_id text,p_project text,p_title text,p_sort text,p_created bigint) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_create_column(p_workspace,p_operation,p_id,p_project,p_title,p_sort,p_created); $$;

revoke all on function public.y01_create_column(uuid,uuid,text,text,text,text,bigint) from public,anon,authenticated;

grant execute on function public.y01_create_column(uuid,uuid,text,text,text,text,bigint) to authenticated;

-- assister_private.y01_create_comment (source: docs/y02-column-comment-create-integration.sql)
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','comment','entity_id',p_id,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.card_comments t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_id));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_create_comment(uuid,uuid,text,text,text,bigint) from public,anon,authenticated;

grant execute on function assister_private.y01_create_comment(uuid,uuid,text,text,text,bigint) to authenticated;

-- public.y01_create_comment (source: docs/y01-comment-create-draft.sql)
create function public.y01_create_comment(p_workspace uuid,p_operation uuid,p_id text,p_card text,p_text text,p_created bigint) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_create_comment(p_workspace,p_operation,p_id,p_card,p_text,p_created); $$;

revoke all on function public.y01_create_comment(uuid,uuid,text,text,text,bigint) from public,anon,authenticated;

grant execute on function public.y01_create_comment(uuid,uuid,text,text,text,bigint) to authenticated;

-- assister_private.y01_set_card_status (source: docs/y02-status-deadline-integration.sql)
create function assister_private.y01_set_card_status(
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

revoke all on function assister_private.y01_set_card_status(uuid,uuid,text,boolean,bigint) from public, anon, authenticated;

grant execute on function assister_private.y01_set_card_status(uuid,uuid,text,boolean,bigint) to authenticated;

-- public.y01_set_card_status (source: docs/y01-card-status-draft.sql)
create function public.y01_set_card_status(p_workspace uuid,p_operation uuid,p_card text,p_done boolean,p_done_at bigint)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_status(p_workspace,p_operation,p_card,p_done,p_done_at);
$$;

revoke all on function public.y01_set_card_status(uuid,uuid,text,boolean,bigint) from public, anon, authenticated;

grant execute on function public.y01_set_card_status(uuid,uuid,text,boolean,bigint) to authenticated;

-- assister_private.y01_set_card_deadline (source: docs/y02-status-deadline-integration.sql)
create function assister_private.y01_set_card_deadline(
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

revoke all on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,text) from public, anon, authenticated;

grant execute on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,text) to authenticated;

-- public.y01_set_card_deadline (source: docs/y01-card-deadline-precision-draft.sql)
create function public.y01_set_card_deadline(p_workspace uuid,p_operation uuid,p_card text,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_deadline(p_workspace,p_operation,p_card,p_date,p_time);
$$;

revoke all on function public.y01_set_card_deadline(uuid,uuid,text,date,text) from public, anon, authenticated;

grant execute on function public.y01_set_card_deadline(uuid,uuid,text,date,text) to authenticated;

-- assister_private.y01_move_card (source: docs/y02-card-move-integration.sql)
create function assister_private.y01_move_card(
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

revoke all on function assister_private.y01_move_card(uuid,uuid,text,text,text) from public, anon, authenticated;

grant execute on function assister_private.y01_move_card(uuid,uuid,text,text,text) to authenticated;

-- public.y01_move_card (source: docs/y01-card-move-draft.sql)
create function public.y01_move_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_sort text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_move_card(p_workspace,p_operation,p_card,p_column,p_sort);
$$;

revoke all on function public.y01_move_card(uuid,uuid,text,text,text) from public, anon, authenticated;

grant execute on function public.y01_move_card(uuid,uuid,text,text,text) to authenticated;

-- assister_private.y01_move_inbox_card (source: docs/y02-inbox-move-integration.sql)
create function assister_private.y01_move_inbox_card(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_sort text,
 p_change_deadline boolean, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
 v_source text; v_project text; v_data jsonb;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_column is null or p_sort is null or length(p_sort)=0 or length(p_sort)>10000
    or p_change_deadline is null or (not p_change_deadline and (p_date is not null or p_time is not null))
    or (p_date is null and p_time is not null)
    or (p_time is not null and p_time !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','move_inbox',
   'column',p_column,'sort',p_sort,'change_deadline',p_change_deadline,'date',p_date,'time',p_time);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 select column_id into v_source from public.cards where workspace_id=p_workspace and owner_id=v_uid and id=p_card
  and deleted_at is null and archived_week_start is null for update;
 if not found or v_source is not null then raise exception 'object unavailable' using errcode='P0002'; end if;
 select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid
  and id=p_column and deleted_at is null for update;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project
  and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 update public.cards as c set column_id=p_column, sort_key=p_sort,
  deadline=case when p_change_deadline then case when p_date is null then null else to_char(p_date,'YYYY-MM-DD') end else deadline end,
  deadline_time=case when p_change_deadline then p_time else deadline_time end,
  updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card
 returning to_jsonb(c) - 'workspace_id' - 'owner_id' into v_data;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',v_data)));
 return 'accepted';
end;
$$;

revoke all on function assister_private.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) from public, anon, authenticated;

grant execute on function assister_private.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) to authenticated;

-- public.y01_move_inbox_card (source: docs/y01-inbox-move-draft.sql)
create function public.y01_move_inbox_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_sort text,p_change_deadline boolean,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_move_inbox_card(p_workspace,p_operation,p_card,p_column,p_sort,p_change_deadline,p_date,p_time);
$$;

revoke all on function public.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) from public, anon, authenticated;

grant execute on function public.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) to authenticated;

-- assister_private.y01_set_project_field (source: docs/y02-project-column-fields-integration.sql)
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','project','entity_id',p_project,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.projects t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_project));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_set_project_field(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function assister_private.y01_set_project_field(uuid,uuid,text,text,jsonb) to authenticated;

-- public.y01_set_project_field (source: docs/y01-project-fields-draft.sql)
create function public.y01_set_project_field(p_workspace uuid,p_operation uuid,p_project text,p_field text,p_value jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_project_field(p_workspace,p_operation,p_project,p_field,p_value); $$;

revoke all on function public.y01_set_project_field(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function public.y01_set_project_field(uuid,uuid,text,text,jsonb) to authenticated;

-- assister_private.y01_set_column_field (source: docs/y02-project-column-fields-integration.sql)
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
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','column','entity_id',p_column,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.board_columns t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_column));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_set_column_field(uuid,uuid,text,text,text) from public,anon,authenticated;

grant execute on function assister_private.y01_set_column_field(uuid,uuid,text,text,text) to authenticated;

-- public.y01_set_column_field (source: docs/y01-column-fields-draft.sql)
create function public.y01_set_column_field(p_workspace uuid,p_operation uuid,p_column text,p_field text,p_value text) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_column_field(p_workspace,p_operation,p_column,p_field,p_value); $$;

revoke all on function public.y01_set_column_field(uuid,uuid,text,text,text) from public,anon,authenticated;

grant execute on function public.y01_set_column_field(uuid,uuid,text,text,text) to authenticated;

-- assister_private.y01_delete_column (source: docs/y02-column-delete-integration.sql)
create function assister_private.y01_delete_column(p_workspace uuid,p_operation uuid,p_column text,p_target text,p_moves jsonb)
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

revoke all on function assister_private.y01_delete_column(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function assister_private.y01_delete_column(uuid,uuid,text,text,jsonb) to authenticated;

-- public.y01_delete_column (source: docs/y01-column-delete-draft.sql)
create function public.y01_delete_column(p_workspace uuid,p_operation uuid,p_column text,p_target text,p_moves jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_delete_column(p_workspace,p_operation,p_column,p_target,p_moves); $$;

revoke all on function public.y01_delete_column(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function public.y01_delete_column(uuid,uuid,text,text,jsonb) to authenticated;

-- assister_private.y01_delete_card (source: docs/y02-card-delete-integration.sql)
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
  perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','delete','data',null)));
 end if;
 return 'accepted';
end;
$$;

revoke all on function assister_private.y01_delete_card(uuid,uuid,text) from public, anon, authenticated;

grant execute on function assister_private.y01_delete_card(uuid,uuid,text) to authenticated;

-- public.y01_delete_card (source: docs/y01-card-delete-draft.sql)
create function public.y01_delete_card(p_workspace uuid,p_operation uuid,p_card text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_delete_card(p_workspace,p_operation,p_card);
$$;

revoke all on function public.y01_delete_card(uuid,uuid,text) from public, anon, authenticated;

grant execute on function public.y01_delete_card(uuid,uuid,text) to authenticated;

-- assister_private.y01_delete_project (source: docs/y02-project-delete-integration.sql)
create function assister_private.y01_delete_project(p_workspace uuid,p_operation uuid,p_project text)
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

revoke all on function assister_private.y01_delete_project(uuid,uuid,text) from public,anon,authenticated;

grant execute on function assister_private.y01_delete_project(uuid,uuid,text) to authenticated;

-- public.y01_delete_project (source: docs/y01-project-delete-draft.sql)
create function public.y01_delete_project(p_workspace uuid,p_operation uuid,p_project text) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_delete_project(p_workspace,p_operation,p_project); $$;

revoke all on function public.y01_delete_project(uuid,uuid,text) from public,anon,authenticated;

grant execute on function public.y01_delete_project(uuid,uuid,text) to authenticated;

-- assister_private.y01_checklist (source: docs/y01-y02-checklist.sql)
create function assister_private.y01_checklist(p_workspace uuid,p_operation uuid,p_item text,p_action text,p_payload jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_card text; v_data jsonb; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_item is null or length(p_item) not between 1 and 512 or p_action is null or p_action not in ('create','title','is_done','sort_key','delete') or p_payload is null or jsonb_typeof(p_payload)<>'object' then raise exception 'invalid operation' using errcode='22023'; end if;
 if p_action='create' then
  if (p_payload - 'card_id' - 'title' - 'sort_key' - 'is_done' - 'created_at') <> '{}'::jsonb or jsonb_typeof(p_payload->'card_id') is distinct from 'string' or length(p_payload->>'card_id') not between 1 and 512 or jsonb_typeof(p_payload->'title') is distinct from 'string' or length(trim(p_payload->>'title')) not between 1 and 10000 or jsonb_typeof(p_payload->'sort_key') is distinct from 'string' or length(trim(p_payload->>'sort_key')) not between 1 and 10000 or jsonb_typeof(p_payload->'is_done') is distinct from 'boolean' or jsonb_typeof(p_payload->'created_at') is distinct from 'number' or (p_payload->>'created_at') !~ '^[0-9]{1,18}$' then raise exception 'invalid operation' using errcode='22023'; end if;
 elsif p_action in ('title','sort_key') then
  if (p_payload - 'value') <> '{}'::jsonb or jsonb_typeof(p_payload->'value') is distinct from 'string' or length(trim(p_payload->>'value')) not between 1 and 10000 then raise exception 'invalid operation' using errcode='22023'; end if;
 elsif p_action='is_done' then
  if (p_payload - 'value') <> '{}'::jsonb or jsonb_typeof(p_payload->'value') is distinct from 'boolean' then raise exception 'invalid operation' using errcode='22023'; end if;
 elsif p_payload <> '{}'::jsonb then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','checklist_item','id',p_item,'action',p_action,'payload',p_payload);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 if p_action='create' then v_card:=p_payload->>'card_id'; else
  select card_id into v_card from public.checklist_items where workspace_id=p_workspace and owner_id=v_uid and id=p_item and deleted_at is null for update;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 end if;
 perform 1 from public.cards c join public.board_columns b on b.workspace_id=c.workspace_id and b.owner_id=c.owner_id and b.id=c.column_id join public.projects p on p.workspace_id=b.workspace_id and p.owner_id=b.owner_id and p.id=b.project_id
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=v_card and c.deleted_at is null and c.archived_week_start is null and b.deleted_at is null and p.deleted_at is null and p.archived_at is null for update of c,b,p;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
 if p_action='create' then
  insert into public.checklist_items as t(workspace_id,owner_id,id,card_id,title,sort_key,is_done,created_at,updated_at) values(p_workspace,v_uid,p_item,v_card,p_payload->>'title',p_payload->>'sort_key',(p_payload->>'is_done')::boolean,(p_payload->>'created_at')::bigint,v_now) on conflict(workspace_id,id) do nothing returning to_jsonb(t)-'workspace_id'-'owner_id' into v_data;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 elsif p_action='delete' then
  update public.checklist_items set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_item;
 else
  update public.checklist_items as t set title=case when p_action='title' then p_payload->>'value' else title end,sort_key=case when p_action='sort_key' then p_payload->>'value' else sort_key end,is_done=case when p_action='is_done' then (p_payload->>'value')::boolean else is_done end,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_item returning to_jsonb(t)-'workspace_id'-'owner_id' into v_data;
 end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','checklist_item','entity_id',p_item,'action',case when p_action='delete' then 'delete' else 'upsert' end,'data',v_data)));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_checklist(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function assister_private.y01_checklist(uuid,uuid,text,text,jsonb) to authenticated;

-- public.y01_checklist (source: docs/y01-y02-checklist.sql)
create function public.y01_checklist(p_workspace uuid,p_operation uuid,p_item text,p_action text,p_payload jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_checklist(p_workspace,p_operation,p_item,p_action,p_payload); $$;

revoke all on function public.y01_checklist(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function public.y01_checklist(uuid,uuid,text,text,jsonb) to authenticated;

-- assister_private.y01_card_link (source: docs/y01-y02-links.sql)
create function assister_private.y01_card_link(p_workspace uuid,p_operation uuid,p_link text,p_action text,p_payload jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_card text; v_data jsonb; v_now bigint; v_url text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_link is null or length(p_link) not between 1 and 512 or p_action is null or p_action not in ('create','edit','delete') or p_payload is null or jsonb_typeof(p_payload)<>'object' then raise exception 'invalid operation' using errcode='22023'; end if;
 if p_action='create' then
  if (p_payload - 'card_id' - 'title' - 'url' - 'sort_key' - 'created_at') <> '{}'::jsonb or jsonb_typeof(p_payload->'card_id') is distinct from 'string' or length(p_payload->>'card_id') not between 1 and 512 or jsonb_typeof(p_payload->'sort_key') is distinct from 'string' or length(trim(p_payload->>'sort_key')) not between 1 and 10000 or jsonb_typeof(p_payload->'created_at') is distinct from 'number' or (p_payload->>'created_at') !~ '^[0-9]{1,18}$' then raise exception 'invalid operation' using errcode='22023'; end if;
 elsif p_action='edit' then
  if (p_payload - 'title' - 'url') <> '{}'::jsonb then raise exception 'invalid operation' using errcode='22023'; end if;
 elsif p_payload <> '{}'::jsonb then raise exception 'invalid operation' using errcode='22023'; end if;
 if p_action in ('create','edit') then
  if jsonb_typeof(p_payload->'title') is distinct from 'string' or length(trim(p_payload->>'title')) not between 1 and 10000 or jsonb_typeof(p_payload->'url') is distinct from 'string' then raise exception 'invalid operation' using errcode='22023'; end if;
  v_url:=p_payload->>'url';
  if length(v_url) not between 1 and 10000 or v_url !~* '^https?://[^/?#@[:space:]]+([/?#][^[:space:]]*)?$' then raise exception 'invalid operation' using errcode='22023'; end if;
 end if;
 v_request:=jsonb_build_object('version',1,'entity','card_link','id',p_link,'action',p_action,'payload',p_payload);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 if p_action='create' then v_card:=p_payload->>'card_id'; else
  select card_id into v_card from public.card_links where workspace_id=p_workspace and owner_id=v_uid and id=p_link and deleted_at is null for update;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 end if;
 perform 1 from public.cards c join public.board_columns b on b.workspace_id=c.workspace_id and b.owner_id=c.owner_id and b.id=c.column_id join public.projects p on p.workspace_id=b.workspace_id and p.owner_id=b.owner_id and p.id=b.project_id
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=v_card and c.deleted_at is null and c.archived_week_start is null and b.deleted_at is null and p.deleted_at is null and p.archived_at is null for update of c,b,p;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
 if p_action='create' then
  insert into public.card_links as t(workspace_id,owner_id,id,card_id,title,url,sort_key,created_at,updated_at) values(p_workspace,v_uid,p_link,v_card,p_payload->>'title',v_url,p_payload->>'sort_key',(p_payload->>'created_at')::bigint,v_now) on conflict(workspace_id,id) do nothing returning to_jsonb(t)-'workspace_id'-'owner_id' into v_data;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 elsif p_action='delete' then
  update public.card_links set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_link;
 else
  update public.card_links as t set title=p_payload->>'title',url=v_url,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_link returning to_jsonb(t)-'workspace_id'-'owner_id' into v_data;
 end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card_link','entity_id',p_link,'action',case when p_action='delete' then 'delete' else 'upsert' end,'data',v_data)));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_card_link(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function assister_private.y01_card_link(uuid,uuid,text,text,jsonb) to authenticated;

-- public.y01_card_link (source: docs/y01-y02-links.sql)
create function public.y01_card_link(p_workspace uuid,p_operation uuid,p_link text,p_action text,p_payload jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_card_link(p_workspace,p_operation,p_link,p_action,p_payload); $$;

revoke all on function public.y01_card_link(uuid,uuid,text,text,jsonb) from public,anon,authenticated;

grant execute on function public.y01_card_link(uuid,uuid,text,text,jsonb) to authenticated;

-- assister_private.y01_assign_label (source: docs/y01-y02-label-assignment.sql)
create function assister_private.y01_assign_label(p_workspace uuid,p_operation uuid,p_card text,p_label text,p_link text,p_assigned boolean)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_result jsonb; v_link public.card_labels%rowtype; v_now bigint; v_changed boolean:=false;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_card is null or length(p_card) not between 1 and 512 or p_label is null or length(p_label) not between 1 and 512 or p_link is null or length(p_link) not between 1 and 512 or p_assigned is null then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','card_label','card',p_card,'label',p_label,'link',p_link,'assigned',p_assigned);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'pending') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return jsonb_build_object('status','conflict'); end if; return v_outcome::jsonb; end if;
 perform 1 from public.cards c join public.board_columns b on b.workspace_id=c.workspace_id and b.owner_id=c.owner_id and b.id=c.column_id join public.projects p on p.workspace_id=b.workspace_id and p.owner_id=b.owner_id and p.id=b.project_id
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null and c.archived_week_start is null and b.deleted_at is null and p.deleted_at is null and p.archived_at is null for update of c,b,p;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.labels where workspace_id=p_workspace and owner_id=v_uid and id=p_label and deleted_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 select * into v_link from public.card_labels where workspace_id=p_workspace and owner_id=v_uid and card_id=p_card and label_id=p_label for update;
 v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
 if not found and p_assigned then
  insert into public.card_labels(workspace_id,owner_id,id,card_id,label_id,created_at,updated_at) values(p_workspace,v_uid,p_link,p_card,p_label,v_now,v_now) on conflict(workspace_id,id) do nothing returning * into v_link;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
  v_changed:=true;
 elsif found and p_assigned and v_link.deleted_at is not null then
  update public.card_labels set deleted_at=null,updated_at=v_now where workspace_id=p_workspace and id=v_link.id returning * into v_link; v_changed:=true;
 elsif found and not p_assigned and v_link.deleted_at is null then
  update public.card_labels set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and id=v_link.id returning * into v_link; v_changed:=true;
 end if;
 if v_changed then
  perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card_label','entity_id',v_link.id,'action',case when p_assigned then 'upsert' else 'delete' end,'data',case when p_assigned then to_jsonb(v_link)-'workspace_id'-'owner_id' else null end)));
 end if;
 v_result:=jsonb_build_object('status','accepted','link_id',v_link.id);
 update assister_private.y01_operation_receipts set outcome=v_result::text where workspace_id=p_workspace and operation_id=p_operation;
 return v_result;
end $$;

revoke all on function assister_private.y01_assign_label(uuid,uuid,text,text,text,boolean) from public,anon,authenticated;

grant execute on function assister_private.y01_assign_label(uuid,uuid,text,text,text,boolean) to authenticated;

-- public.y01_assign_label (source: docs/y01-y02-label-assignment.sql)
create function public.y01_assign_label(p_workspace uuid,p_operation uuid,p_card text,p_label text,p_link text,p_assigned boolean) returns jsonb language sql security invoker set search_path = '' as $$ select assister_private.y01_assign_label(p_workspace,p_operation,p_card,p_label,p_link,p_assigned); $$;

revoke all on function public.y01_assign_label(uuid,uuid,text,text,text,boolean) from public,anon,authenticated;

grant execute on function public.y01_assign_label(uuid,uuid,text,text,text,boolean) to authenticated;

-- assister_private.y01_create_and_assign_label (source: docs/y01-y02-label-create-assign.sql)
create function assister_private.y01_create_and_assign_label(p_workspace uuid,p_operation uuid,p_card text,p_label text,p_link text,p_name text,p_normalized text,p_created bigint)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_result jsonb; v_label public.labels%rowtype; v_link public.card_labels%rowtype; v_now bigint; v_events jsonb:='[]'::jsonb;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_card is null or length(p_card) not between 1 and 512 or p_label is null or length(p_label) not between 1 and 512 or p_link is null or length(p_link) not between 1 and 512 or p_name is null or length(trim(p_name)) not between 1 and 10000 or p_name<>btrim(p_name,U&'\0009\000A\000B\000C\000D\001C\001D\001E\001F\0020\00A0\1680\2000\2001\2002\2003\2004\2005\2006\2007\2008\2009\200A\2028\2029\202F\205F\3000') or p_normalized is null or p_normalized<>lower(p_name collate pg_catalog."default") or p_created is null or p_created<0 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','label_assignment','card',p_card,'label',p_label,'link',p_link,'name',p_name,'normalized',p_normalized,'created_at',p_created);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'pending') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return jsonb_build_object('status','conflict'); end if; return v_outcome::jsonb; end if;
 perform 1 from public.cards c join public.board_columns b on b.workspace_id=c.workspace_id and b.owner_id=c.owner_id and b.id=c.column_id join public.projects p on p.workspace_id=b.workspace_id and p.owner_id=b.owner_id and p.id=b.project_id
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null and c.archived_week_start is null and b.deleted_at is null and p.deleted_at is null and p.archived_at is null for update of c,b,p;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
 select * into v_label from public.labels where workspace_id=p_workspace and owner_id=v_uid and normalized_name=p_normalized for update;
 if found and v_label.deleted_at is not null then raise exception 'object unavailable' using errcode='P0002'; end if;
 if not found then
  insert into public.labels(workspace_id,owner_id,id,name,normalized_name,created_at,updated_at) values(p_workspace,v_uid,p_label,p_name,p_normalized,p_created,v_now) on conflict(workspace_id,id) do nothing returning * into v_label;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
  v_events:=v_events || jsonb_build_array(jsonb_build_object('entity_type','label','entity_id',v_label.id,'action','upsert','data',to_jsonb(v_label)-'workspace_id'-'owner_id'));
 end if;
 select * into v_link from public.card_labels where workspace_id=p_workspace and owner_id=v_uid and card_id=p_card and label_id=v_label.id for update;
 if not found then
  insert into public.card_labels(workspace_id,owner_id,id,card_id,label_id,created_at,updated_at) values(p_workspace,v_uid,p_link,p_card,v_label.id,p_created,v_now) on conflict(workspace_id,id) do nothing returning * into v_link;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
  v_events:=v_events || jsonb_build_array(jsonb_build_object('entity_type','card_label','entity_id',v_link.id,'action','upsert','data',to_jsonb(v_link)-'workspace_id'-'owner_id'));
 elsif v_link.deleted_at is not null then
  update public.card_labels set deleted_at=null,updated_at=v_now where workspace_id=p_workspace and id=v_link.id returning * into v_link;
  v_events:=v_events || jsonb_build_array(jsonb_build_object('entity_type','card_label','entity_id',v_link.id,'action','upsert','data',to_jsonb(v_link)-'workspace_id'-'owner_id'));
 end if;
 if jsonb_array_length(v_events)>0 then perform assister_private.y02_append_changes(p_workspace,p_operation,v_events); end if;
 v_result:=jsonb_build_object('status','accepted','label_id',v_label.id,'link_id',v_link.id);
 update assister_private.y01_operation_receipts set outcome=v_result::text where workspace_id=p_workspace and operation_id=p_operation;
 return v_result;
end $$;

revoke all on function assister_private.y01_create_and_assign_label(uuid,uuid,text,text,text,text,text,bigint) from public,anon,authenticated;

grant execute on function assister_private.y01_create_and_assign_label(uuid,uuid,text,text,text,text,text,bigint) to authenticated;

-- public.y01_create_and_assign_label (source: docs/y01-y02-label-create-assign.sql)
create function public.y01_create_and_assign_label(p_workspace uuid,p_operation uuid,p_card text,p_label text,p_link text,p_name text,p_normalized text,p_created bigint) returns jsonb language sql security invoker set search_path = '' as $$ select assister_private.y01_create_and_assign_label(p_workspace,p_operation,p_card,p_label,p_link,p_name,p_normalized,p_created); $$;

revoke all on function public.y01_create_and_assign_label(uuid,uuid,text,text,text,text,text,bigint) from public,anon,authenticated;

grant execute on function public.y01_create_and_assign_label(uuid,uuid,text,text,text,text,text,bigint) to authenticated;

-- assister_private.y01_set_card_recurrence (source: docs/y01-y02-recurrence-toggle.sql)
create function assister_private.y01_set_card_recurrence(p_workspace uuid,p_operation uuid,p_card text,p_enabled boolean)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_data jsonb;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_card is null or length(p_card) not between 1 and 512 or p_enabled is null then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','card','id',p_card,'action','set_recurrence','enabled',p_enabled);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 update public.cards as c set recurrence_id=case when p_enabled then p_card else null end,recurrence_week_start=null,updated_at=(extract(epoch from statement_timestamp())*1000)::bigint where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null returning to_jsonb(c)-'workspace_id'-'owner_id' into v_data;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',v_data)));
 return 'accepted';
end $$;

revoke all on function assister_private.y01_set_card_recurrence(uuid,uuid,text,boolean) from public,anon,authenticated;

grant execute on function assister_private.y01_set_card_recurrence(uuid,uuid,text,boolean) to authenticated;

-- public.y01_set_card_recurrence (source: docs/y01-y02-recurrence-toggle.sql)
create function public.y01_set_card_recurrence(p_workspace uuid,p_operation uuid,p_card text,p_enabled boolean) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_card_recurrence(p_workspace,p_operation,p_card,p_enabled); $$;

revoke all on function public.y01_set_card_recurrence(uuid,uuid,text,boolean) from public,anon,authenticated;

grant execute on function public.y01_set_card_recurrence(uuid,uuid,text,boolean) to authenticated;

-- assister_private.y01_create_recurring_instance (source: docs/y01-y02-recurring-instance.sql)
create function assister_private.y01_create_recurring_instance(
 p_workspace uuid,p_operation uuid,p_template text,p_week date,p_snapshot jsonb,p_items jsonb
) returns jsonb language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_result jsonb;
 v_card public.cards%rowtype; v_existing public.cards%rowtype; v_template public.cards%rowtype;
 v_item jsonb; v_items jsonb:='[]'::jsonb; v_events jsonb; v_now bigint; v_deadline date;
begin
 -- This lock serializes participating operations in a workspace; direct writes remain a known bypass.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_template is null or length(p_template) not between 1 and 512 or p_week is null or p_week<'0001-01-01'::date or p_week>'9999-12-31'::date or extract(isodow from p_week)<>1 or p_snapshot is null or jsonb_typeof(p_snapshot)<>'object' or p_items is null or jsonb_typeof(p_items)<>'array' then raise exception 'invalid operation' using errcode='22023'; end if;
 if (p_snapshot - 'id' - 'column_id' - 'title' - 'description' - 'sort_key' - 'deadline' - 'deadline_time' - 'source' - 'created_at') <> '{}'::jsonb
  or jsonb_typeof(p_snapshot->'id') is distinct from 'string' or length(p_snapshot->>'id') not between 1 and 512
  or jsonb_typeof(p_snapshot->'column_id') is distinct from 'string' or length(p_snapshot->>'column_id') not between 1 and 512
  or jsonb_typeof(p_snapshot->'title') is distinct from 'string' or length(trim(p_snapshot->>'title')) not between 1 and 10000
  or jsonb_typeof(p_snapshot->'description') is distinct from 'string' or length(p_snapshot->>'description')>10000
  or jsonb_typeof(p_snapshot->'sort_key') is distinct from 'string' or length(trim(p_snapshot->>'sort_key')) not between 1 and 10000
  or jsonb_typeof(p_snapshot->'source') is distinct from 'string' or p_snapshot->>'source' not in ('manual','voice')
  or jsonb_typeof(p_snapshot->'created_at') is distinct from 'number' or (p_snapshot->>'created_at') !~ '^[0-9]{1,18}$'
  or jsonb_typeof(p_snapshot->'deadline') is null or jsonb_typeof(p_snapshot->'deadline') not in ('string','null')
  or jsonb_typeof(p_snapshot->'deadline_time') is null or jsonb_typeof(p_snapshot->'deadline_time') not in ('string','null')
  or (p_snapshot->>'deadline' is null and p_snapshot->>'deadline_time' is not null)
  or (p_snapshot->>'deadline_time' is not null and p_snapshot->>'deadline_time' !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then raise exception 'invalid operation' using errcode='22023'; end if;
 if p_snapshot->>'deadline' is not null then
  if p_snapshot->>'deadline' !~ '^\d{4}-\d{2}-\d{2}$' then raise exception 'invalid operation' using errcode='22023'; end if;
  begin v_deadline:=(p_snapshot->>'deadline')::date; exception when datetime_field_overflow or invalid_datetime_format then raise exception 'invalid operation' using errcode='22023'; end;
  if to_char(v_deadline,'YYYY-MM-DD')<>p_snapshot->>'deadline' then raise exception 'invalid operation' using errcode='22023'; end if;
 end if;
 if jsonb_array_length(p_items)>10000 or exists(select 1 from jsonb_array_elements(p_items) x where jsonb_typeof(x)<>'object' or (x - 'id' - 'title' - 'sort_key')<>'{}'::jsonb or jsonb_typeof(x->'id') is distinct from 'string' or length(x->>'id') not between 1 and 512 or jsonb_typeof(x->'title') is distinct from 'string' or length(trim(x->>'title')) not between 1 and 10000 or jsonb_typeof(x->'sort_key') is distinct from 'string' or length(trim(x->>'sort_key')) not between 1 and 10000) or (select count(distinct x->>'id') from jsonb_array_elements(p_items) x)<>jsonb_array_length(p_items) then raise exception 'invalid operation' using errcode='22023'; end if;
 -- Bound input allocation. Oversized local actions must remain queued for explicit resolution.
 if octet_length(p_snapshot::text)::bigint + octet_length(p_items::text)::bigint > 8388608 then raise exception 'operation too large' using errcode='54000'; end if;
 v_request:=jsonb_build_object('version',1,'entity','recurring_instance','template',p_template,'week',p_week,'snapshot',p_snapshot,'items',p_items);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'pending') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior<>v_request then return jsonb_build_object('status','conflict'); end if;
  return v_outcome::jsonb;
 end if;
 -- Another device may already have created even a subsequently deleted instance.
 select * into v_existing from public.cards where workspace_id=p_workspace and owner_id=v_uid and recurrence_id=p_template and recurrence_week_start=to_char(p_week,'YYYY-MM-DD') for update;
 if found then
  v_result:=jsonb_build_object('status','duplicate','existing_card_id',v_existing.id);
  update assister_private.y01_operation_receipts set outcome=v_result::text where workspace_id=p_workspace and operation_id=p_operation;
  return v_result;
 end if;
 select * into v_template from public.cards where workspace_id=p_workspace and owner_id=v_uid and id=p_template and recurrence_id=p_template and recurrence_week_start is null and deleted_at is null and archived_week_start is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.board_columns source
 join public.board_columns target on target.workspace_id=source.workspace_id and target.owner_id=source.owner_id and target.project_id=source.project_id
 join public.projects p on p.workspace_id=source.workspace_id and p.owner_id=source.owner_id and p.id=source.project_id
 where source.workspace_id=p_workspace and source.owner_id=v_uid and source.id=v_template.column_id and source.deleted_at is null
 and target.id=p_snapshot->>'column_id' and target.deleted_at is null and p.deleted_at is null and p.archived_at is null for update of source,target,p;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 -- Keep the local snapshot; do not silently substitute the server's potentially newer template.
 v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,done_at,deadline,deadline_time,carry_count,archived_week_start,created_at,updated_at,deleted_at,archived_sort_key,source,recurrence_id,recurrence_week_start)
 values(p_workspace,v_uid,p_snapshot->>'id',p_snapshot->>'column_id',p_snapshot->>'title',p_snapshot->>'description',p_snapshot->>'sort_key',false,null,p_snapshot->>'deadline',p_snapshot->>'deadline_time',0,null,(p_snapshot->>'created_at')::bigint,v_now,null,null,p_snapshot->>'source',p_template,to_char(p_week,'YYYY-MM-DD'))
 on conflict do nothing returning * into v_card;
 if not found then
  -- A non-participating direct write can race; never claim it was our accepted instance.
  select * into v_existing from public.cards where workspace_id=p_workspace and owner_id=v_uid and recurrence_id=p_template and recurrence_week_start=to_char(p_week,'YYYY-MM-DD') for update;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
  v_result:=jsonb_build_object('status','duplicate','existing_card_id',v_existing.id);
  update assister_private.y01_operation_receipts set outcome=v_result::text where workspace_id=p_workspace and operation_id=p_operation;
  return v_result;
 end if;
 for v_item in select value from jsonb_array_elements(p_items) loop
  insert into public.checklist_items(workspace_id,owner_id,id,card_id,title,sort_key,is_done,created_at,updated_at)
  values(p_workspace,v_uid,v_item->>'id',v_card.id,v_item->>'title',v_item->>'sort_key',false,(p_snapshot->>'created_at')::bigint,v_now);
 end loop;
 select coalesce(jsonb_agg(jsonb_build_object('entity_type','checklist_item','entity_id',c.id,'action','upsert','data',to_jsonb(c)-'workspace_id'-'owner_id') order by x.ordinality),'[]'::jsonb)
 into v_items from jsonb_array_elements(p_items) with ordinality x(item,ordinality)
 join public.checklist_items c on c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=x.item->>'id' and c.card_id=v_card.id;
 v_events:=jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',v_card.id,'action','upsert','data',to_jsonb(v_card)-'workspace_id'-'owner_id')) || v_items;
 -- The client reader has a 16 MiB encoded group limit; never publish an unreadable group.
 if octet_length(v_events::text)>16000000 then raise exception 'operation too large' using errcode='54000'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,v_events);
 v_result:=jsonb_build_object('status','accepted','card_id',v_card.id);
 update assister_private.y01_operation_receipts set outcome=v_result::text where workspace_id=p_workspace and operation_id=p_operation;
 return v_result;
end $$;

revoke all on function assister_private.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) from public,anon,authenticated;

grant execute on function assister_private.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) to authenticated;

-- public.y01_create_recurring_instance (source: docs/y01-y02-recurring-instance.sql)
create function public.y01_create_recurring_instance(p_workspace uuid,p_operation uuid,p_template text,p_week date,p_snapshot jsonb,p_items jsonb)
returns jsonb language sql security invoker set search_path = '' as $$ select assister_private.y01_create_recurring_instance(p_workspace,p_operation,p_template,p_week,p_snapshot,p_items); $$;

revoke all on function public.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) from public,anon,authenticated;

grant execute on function public.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) to authenticated;

-- assister_private.y01_return_archived_card (source: docs/y01-y02-return-archived-card.sql)
create function assister_private.y01_return_archived_card(
 p_workspace uuid,p_operation uuid,p_card text,p_expected_week text,p_target text,p_sort_key text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
 v_card public.cards%rowtype; v_project text; v_archived_at bigint; v_week date; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_card is null or length(p_card) not between 1 and 512
  or p_expected_week is null or p_expected_week !~ '^\d{4}-\d{2}-\d{2}$'
  or (p_target is not null and length(p_target) not between 1 and 512)
  or p_sort_key is null or length(trim(p_sort_key))=0 or length(p_sort_key)>10000
 then raise exception 'invalid operation' using errcode='22023'; end if;
 begin v_week:=p_expected_week::date; exception when datetime_field_overflow or invalid_datetime_format then
  raise exception 'invalid operation' using errcode='22023'; end;
 if to_char(v_week,'YYYY-MM-DD')<>p_expected_week or extract(isodow from v_week)<>1 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','card','id',p_card,'action','return_archived',
   'expected_week',p_expected_week,'target',p_target,'sort_key',p_sort_key);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'pending') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior<>v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 select * into v_card from public.cards where workspace_id=p_workspace and owner_id=v_uid and id=p_card for update;
 if not found or v_card.deleted_at is not null then raise exception 'object unavailable' using errcode='P0002'; end if;
 if v_card.archived_week_start is null then
  v_outcome:='already_returned';
 elsif v_card.archived_week_start<>p_expected_week then
  v_outcome:='archive_changed';
 else
  if v_card.column_id is null then
   if p_target is not null then raise exception 'destination unavailable' using errcode='P0002'; end if;
  else
   select p.id,p.archived_at into v_project,v_archived_at from public.board_columns source
   join public.projects p on p.workspace_id=source.workspace_id and p.owner_id=source.owner_id and p.id=source.project_id
   where source.workspace_id=p_workspace and source.owner_id=v_uid and source.id=v_card.column_id
     and source.deleted_at is null and p.deleted_at is null for update of source,p;
   if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
   if v_archived_at is not null then
    v_outcome:='project_archived';
   else
    perform 1 from public.board_columns target where target.workspace_id=p_workspace and target.owner_id=v_uid
     and target.id=p_target and target.project_id=v_project and target.kind='current_week' and target.deleted_at is null for update;
    if not found or (select count(*) from public.board_columns target where target.workspace_id=p_workspace
      and target.owner_id=v_uid and target.project_id=v_project and target.kind='current_week' and target.deleted_at is null)<>1
    then raise exception 'destination unavailable' using errcode='P0002'; end if;
   end if;
  end if;
  if v_outcome is null then
   v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
   update public.cards set column_id=p_target,sort_key=p_sort_key,is_done=false,done_at=null,
     archived_week_start=null,archived_sort_key=null,updated_at=v_now
   where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null
     and archived_week_start=p_expected_week returning * into v_card;
   if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
   perform assister_private.y02_append_changes(p_workspace,p_operation,
    jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert',
      'data',to_jsonb(v_card)-'workspace_id'-'owner_id')));
   v_outcome:='accepted';
  end if;
 end if;
 update assister_private.y01_operation_receipts set outcome=v_outcome
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
 return v_outcome;
end $$;

revoke all on function assister_private.y01_return_archived_card(uuid,uuid,text,text,text,text) from public,anon,authenticated;

grant execute on function assister_private.y01_return_archived_card(uuid,uuid,text,text,text,text) to authenticated;

-- public.y01_return_archived_card (source: docs/y01-y02-return-archived-card.sql)
create function public.y01_return_archived_card(p_workspace uuid,p_operation uuid,p_card text,p_expected_week text,p_target text,p_sort_key text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_return_archived_card(p_workspace,p_operation,p_card,p_expected_week,p_target,p_sort_key);
$$;

revoke all on function public.y01_return_archived_card(uuid,uuid,text,text,text,text) from public,anon,authenticated;

grant execute on function public.y01_return_archived_card(uuid,uuid,text,text,text,text) to authenticated;

-- assister_private.ensure_personal_workspace (source: docs/y02-h02-workspace-integration.sql)
create or replace function assister_private.ensure_personal_workspace(p_time_zone text)
returns table(workspace_id uuid, time_zone text)
language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid();
 v_workspace public.workspaces%rowtype;
 v_changed boolean := false;
begin
 if v_uid is null or not exists (
   select 1 from auth.users u where u.id=v_uid and u.email_confirmed_at is not null
     and coalesce(u.is_anonymous,false)=false
 ) then raise exception 'A confirmed account is required' using errcode='42501'; end if;
 if p_time_zone is null or not exists(select 1 from pg_catalog.pg_timezone_names z where z.name=p_time_zone)
 then raise exception 'Invalid time zone' using errcode='22023'; end if;
 insert into public.workspaces as w(owner_id,time_zone) values(v_uid,p_time_zone)
 on conflict(owner_id) do nothing returning w.* into v_workspace;
 if found then
  v_changed:=true;
 else
  select w.* into strict v_workspace from public.workspaces w where w.owner_id=v_uid for update;
  if v_workspace.time_zone is null then
   update public.workspaces w set time_zone=p_time_zone where w.id=v_workspace.id returning w.* into v_workspace;
   v_changed:=true;
  end if;
 end if;
 if v_changed then
  perform assister_private.y02_append_changes(v_workspace.id,pg_catalog.gen_random_uuid(),
   jsonb_build_array(jsonb_build_object('entity_type','workspace','entity_id',v_workspace.id::text,
      'action','upsert','data',to_jsonb(v_workspace)-'owner_id')));
 end if;
 return query select v_workspace.id,v_workspace.time_zone;
end $$;


-- Restoring a deleted card (local undo of deletion). Accepted only while the
-- deletion being undone is still the card's latest revision; any later change
-- (or history pruned past it) is a conflict, so a stale undo never resurrects data.
create index y02_revision_events_entity on assister_private.y02_revision_events(owner_id,entity_type,entity_id,revision desc);

-- assister_private.y01_restore_deleted_card
create function assister_private.y01_restore_deleted_card(p_workspace uuid,p_operation uuid,p_card text,p_delete_operation uuid)
returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
 v_card public.cards%rowtype; v_last_operation uuid; v_last_action text; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_delete_operation is null or p_operation=p_delete_operation
  or p_card is null or length(p_card) not between 1 and 512
 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','card','id',p_card,'action','restore','delete_operation',p_delete_operation);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'pending') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior<>v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 select * into v_card from public.cards where workspace_id=p_workspace and owner_id=v_uid and id=p_card for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 if v_card.deleted_at is null then
  v_outcome:='already_restored';
 else
  select e.operation_id,e.action into v_last_operation,v_last_action from assister_private.y02_revision_events e
  where e.owner_id=v_uid and e.entity_type='card' and e.entity_id=p_card order by e.revision desc limit 1;
  if v_last_operation is distinct from p_delete_operation or v_last_action is distinct from 'delete' then
   v_outcome:='conflict';
  elsif v_card.column_id is not null and not exists(
   select 1 from public.board_columns c join public.projects p
     on p.workspace_id=c.workspace_id and p.owner_id=c.owner_id and p.id=c.project_id
   where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=v_card.column_id
     and c.deleted_at is null and p.deleted_at is null and p.archived_at is null)
  then
   v_outcome:='unavailable';
  else
   v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
   update public.cards set deleted_at=null,updated_at=v_now
   where workspace_id=p_workspace and owner_id=v_uid and id=p_card returning * into v_card;
   perform assister_private.y02_append_changes(p_workspace,p_operation,
    jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert',
      'data',to_jsonb(v_card)-'workspace_id'-'owner_id')));
   v_outcome:='accepted';
  end if;
 end if;
 update assister_private.y01_operation_receipts set outcome=v_outcome
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
 return v_outcome;
end $$;
revoke all on function assister_private.y01_restore_deleted_card(uuid,uuid,text,uuid) from public,anon,authenticated;
grant execute on function assister_private.y01_restore_deleted_card(uuid,uuid,text,uuid) to authenticated;
create function public.y01_restore_deleted_card(p_workspace uuid,p_operation uuid,p_card text,p_delete_operation uuid)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_restore_deleted_card(p_workspace,p_operation,p_card,p_delete_operation);
$$;
revoke all on function public.y01_restore_deleted_card(uuid,uuid,text,uuid) from public,anon,authenticated;
grant execute on function public.y01_restore_deleted_card(uuid,uuid,text,uuid) to authenticated;

-- Account time zone: the only synced profile setting (local keys account_time_zone,
-- account_time_zone_pending, account_time_zone_pending_from). A pending zone applies
-- from the given moment; both pending fields are set or cleared together.
alter table public.workspaces add column pending_time_zone text, add column pending_time_zone_from bigint,
 add constraint workspaces_pending_time_zone_pair check ((pending_time_zone is null)=(pending_time_zone_from is null));

-- assister_private.y01_set_account_time_zone
create function assister_private.y01_set_account_time_zone(p_workspace uuid,p_operation uuid,p_current text,p_pending text,p_pending_from bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_workspace public.workspaces%rowtype;
begin
 select * into v_workspace from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_current is null
  or (p_pending is null)<>(p_pending_from is null) or p_pending_from<0
  or not exists(select 1 from pg_catalog.pg_timezone_names z where z.name=p_current)
  or (p_pending is not null and not exists(select 1 from pg_catalog.pg_timezone_names z where z.name=p_pending))
 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','account','id',p_workspace,'action','set','field','time_zone',
   'value',jsonb_build_object('current',p_current,'pending',p_pending,'pending_from',p_pending_from));
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior<>v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 if v_workspace.time_zone is distinct from p_current or v_workspace.pending_time_zone is distinct from p_pending
  or v_workspace.pending_time_zone_from is distinct from p_pending_from then
  update public.workspaces set time_zone=p_current,pending_time_zone=p_pending,pending_time_zone_from=p_pending_from
  where id=p_workspace returning * into v_workspace;
  perform assister_private.y02_append_changes(p_workspace,p_operation,
   jsonb_build_array(jsonb_build_object('entity_type','workspace','entity_id',p_workspace::text,'action','upsert',
     'data',to_jsonb(v_workspace)-'owner_id')));
 end if;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_set_account_time_zone(uuid,uuid,text,text,bigint) from public,anon,authenticated;
grant execute on function assister_private.y01_set_account_time_zone(uuid,uuid,text,text,bigint) to authenticated;
create function public.y01_set_account_time_zone(p_workspace uuid,p_operation uuid,p_current text,p_pending text,p_pending_from bigint)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_account_time_zone(p_workspace,p_operation,p_current,p_pending,p_pending_from);
$$;
revoke all on function public.y01_set_account_time_zone(uuid,uuid,text,text,bigint) from public,anon,authenticated;
grant execute on function public.y01_set_account_time_zone(uuid,uuid,text,text,bigint) to authenticated;

-- Close the direct-write bypass: clients keep owner-scoped SELECT through RLS only.
do $$
declare
 t text; v_table regclass; col text; role_name text; privilege_name text;
begin
 foreach t in array array['workspaces','projects','board_columns','cards','checklist_items',
   'labels','card_labels','card_links','card_comments','closed_weeks','closed_week_projects','week_summary_cards'] loop
  v_table:=to_regclass(format('public.%I',t));
  if v_table is null then raise exception 'missing protected table: %',t using errcode='42P01'; end if;
  execute format('revoke insert, update, delete, truncate, references, trigger on table %s from public, anon, authenticated',v_table);
  -- Table revocation alone does not remove independent column-level grants.
  for col in select a.attname from pg_catalog.pg_attribute a
    where a.attrelid=v_table and a.attnum>0 and not a.attisdropped loop
   execute format('revoke insert (%1$I), update (%1$I), references (%1$I) on table %2$s from public, anon, authenticated',col,v_table);
  end loop;
  -- Fail closed if privileges are inherited through some other role.
  foreach role_name in array array['anon','authenticated'] loop
   foreach privilege_name in array array['INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER'] loop
    if has_table_privilege(role_name,v_table,privilege_name) then
     raise exception 'remaining % privilege for % on %',privilege_name,role_name,v_table using errcode='42501';
    end if;
   end loop;
   foreach privilege_name in array array['INSERT','UPDATE','REFERENCES'] loop
    if has_any_column_privilege(role_name,v_table,privilege_name) then
     raise exception 'remaining column % privilege for % on %',privilege_name,role_name,v_table using errcode='42501';
    end if;
   end loop;
  end loop;
 end loop;
end $$;

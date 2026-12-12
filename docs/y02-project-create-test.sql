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
select assister_private.y02_append_changes('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','[{"entity_type":"test","entity_id":"reserved","action":"delete","data":null}]');
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; cols jsonb := '[{"id":"c1","title":"Current","kind":"current_week","sort_key":"a"},{"id":"c2","title":"Next","kind":"next_week","sort_key":"b"},{"id":"c3","title":"Later","kind":"later","sort_key":"c"}]'; begin
 outcome:=public.y01_create_project('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','new-project','Name','a','green',false,1,cols);
 if outcome <> 'accepted' then raise exception 'create failed'; end if;
 outcome:=public.y01_create_project('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','new-project','Name','a','green',false,1,cols);
 if outcome <> 'accepted' then raise exception 'retry failed'; end if;
 outcome:=public.y01_create_project('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','new-project','Changed','a','green',false,1,cols);
 if outcome <> 'conflict' then raise exception 'conflict failed'; end if;
 if (select count(*) from public.board_columns where workspace_id='61000000-0000-4000-8000-000000000001' and project_id='new-project')<>3 then raise exception 'missing columns'; end if;
 if (select count(*) from public.y02_read_changes(1,200))<>4 then raise exception 'revision count'; end if;
 if not exists(select 1 from public.y02_read_changes(1,1) where revision=2 and event_index=0 and event_count=4 and entity_type='project' and entity_id='new-project' and data->>'name'='Name' and not(data ? 'owner_id')) then raise exception 'project event'; end if;
 if not exists(select 1 from public.y02_read_changes(2,1) where revision=3 and event_index=1 and event_count=4 and entity_type='column' and entity_id='c1' and data->>'project_id'='new-project') then raise exception 'column event'; end if;
 if not exists(select 1 from public.y02_read_changes(4,1) where revision=5 and event_index=3 and event_count=4 and entity_id='c3') then raise exception 'last event'; end if;
 begin perform public.y01_create_project('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','rollback-project','Name','a','green',false,1,'[{"id":"rc1","title":"Current","kind":"current_week","sort_key":"a"},{"id":"rc2","title":"Next","kind":"next_week","sort_key":"b"},{"id":"rc3","title":"Later","kind":"later","sort_key":"c"}]'); raise exception 'collision accepted' using errcode='22000'; exception when unique_violation then null; end;
 if exists(select 1 from public.projects where workspace_id='61000000-0000-4000-8000-000000000001' and id='rollback-project') or exists(select 1 from public.board_columns where workspace_id='61000000-0000-4000-8000-000000000001' and id in ('rc1','rc2','rc3')) then raise exception 'partial rollback'; end if;
 if exists(select 1 from public.y02_read_changes(5,200)) then raise exception 'duplicate events'; end if;
 begin perform public.y01_create_project('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','duplicate-columns','Name','a','green',false,1,cols); raise exception 'column collision accepted' using errcode='22000'; exception when no_data_found then null; end;
 if exists(select 1 from public.projects where workspace_id='61000000-0000-4000-8000-000000000001' and id='duplicate-columns') then raise exception 'partial project'; end if;
 begin perform public.y01_create_project('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000003','stolen','Name','a','green',false,1,cols); raise exception 'foreign accepted' using errcode='22000'; exception when insufficient_privilege then null; end;
end $$;
reset role;
do $$ begin if exists(select 1 from assister_private.y01_operation_receipts where operation_id in ('71000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000003')) then raise exception 'failed receipt'; end if; if has_function_privilege('anon','public.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb)','execute') then raise exception 'anon'; end if; end $$;
rollback;
select 'Y02_PROJECT_CREATE_TRANSACTION_OK' as result;

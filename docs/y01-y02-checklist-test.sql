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

-- Experimental Y01/Y02 checklist handler; requires Y01 receipts and Y02 revision log. NOT a migration.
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
create function public.y01_checklist(p_workspace uuid,p_operation uuid,p_item text,p_action text,p_payload jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_checklist(p_workspace,p_operation,p_item,p_action,p_payload); $$;
revoke all on function public.y01_checklist(uuid,uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function public.y01_checklist(uuid,uuid,text,text,jsonb) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project','P','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','col','project','C','custom','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card','col','C','','a',false,0,1,1);
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
select assister_private.y02_append_changes('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','[{"entity_type":"test","entity_id":"reserved","action":"delete","data":null}]');
set local role authenticated;
do $$ declare outcome text; payload jsonb:='{"card_id":"card","title":"First","sort_key":"a","is_done":false,"created_at":1}'; begin
 begin perform public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','rollback','create',payload); raise exception 'collision accepted' using errcode='22000'; exception when unique_violation then null; end;
 if exists(select 1 from public.checklist_items where id='rollback') then raise exception 'rollback failed'; end if;
 outcome:=public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','item','create',payload); if outcome<>'accepted' then raise exception 'create'; end if;
 outcome:=public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','item','create',payload); if outcome<>'accepted' then raise exception 'retry'; end if;
 outcome:=public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','item','delete','{}'); if outcome<>'conflict' then raise exception 'conflict'; end if;
 outcome:=public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','item','title','{"value":"Renamed"}'); if outcome<>'accepted' then raise exception 'title'; end if;
 outcome:=public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','item','is_done','{"value":true}'); if outcome<>'accepted' then raise exception 'done'; end if;
 outcome:=public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','item','sort_key','{"value":"z"}'); if outcome<>'accepted' then raise exception 'sort'; end if;
 outcome:=public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000005','item','delete','{}'); if outcome<>'accepted' then raise exception 'delete'; end if;
 begin perform public.y01_checklist('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','item','title','{"value":"late"}'); raise exception 'deleted accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_checklist('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000007','item','create',payload); raise exception 'foreign accepted' using errcode='22000'; exception when insufficient_privilege then null; end;
 if not exists(select 1 from public.y02_read_changes(1,1) where revision=2 and entity_type='checklist_item' and data->>'card_id'='card' and data->>'title'='First') then raise exception 'create event'; end if;
 if not exists(select 1 from public.y02_read_changes(4,1) where revision=5 and data->>'sort_key'='z' and (data->>'is_done')::boolean) then raise exception 'edit event'; end if;
 if not exists(select 1 from public.y02_read_changes(5,1) where revision=6 and action='delete' and entity_id='item' and data is null) then raise exception 'delete event'; end if;
 if exists(select 1 from public.y02_read_changes(6,200)) then raise exception 'duplicate event'; end if;
end $$;
reset role;
do $$ begin if (select count(*) from assister_private.y01_operation_receipts)<>5 then raise exception 'receipt count'; end if; if has_function_privilege('anon','public.y01_checklist(uuid,uuid,text,text,jsonb)','execute') then raise exception 'anon'; end if; end $$;
rollback;
select 'Y01_Y02_CHECKLIST_TRANSACTION_OK' as result;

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

-- Experimental Y01/Y02 recurring instance. NOT a migration.
-- The request is an immutable snapshot captured by the originating device.
-- A competing instance for the same recurrence/week returns duplicate, never accepted.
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
 -- The experimental reader has a 16 MiB encoded group limit; never publish an unreadable group.
 if octet_length(v_events::text)>16000000 then raise exception 'operation too large' using errcode='54000'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,v_events);
 v_result:=jsonb_build_object('status','accepted','card_id',v_card.id);
 update assister_private.y01_operation_receipts set outcome=v_result::text where workspace_id=p_workspace and operation_id=p_operation;
 return v_result;
end $$;
revoke all on function assister_private.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) from public,anon,authenticated;
grant execute on function assister_private.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) to authenticated;
create function public.y01_create_recurring_instance(p_workspace uuid,p_operation uuid,p_template text,p_week date,p_snapshot jsonb,p_items jsonb)
returns jsonb language sql security invoker set search_path = '' as $$ select assister_private.y01_create_recurring_instance(p_workspace,p_operation,p_template,p_week,p_snapshot,p_items); $$;
revoke all on function public.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) from public,anon,authenticated;
grant execute on function public.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project','P','a',false,1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','other-project','O','b',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','source','project','C','custom','a',1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','other-column','other-project','O','custom','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,recurrence_id,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','template','source','Server changed','server description','a',false,0,'template',1,1);
insert into public.checklist_items(workspace_id,owner_id,id,card_id,title,sort_key,is_done,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','collision','template','Template item','a',false,1,1);
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
select assister_private.y02_append_changes('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','[{"entity_type":"test","entity_id":"reserved","action":"delete","data":null}]');
set local role authenticated;
do $$ declare outcome jsonb; snapshot jsonb:='{"id":"instance-one","column_id":"source","title":"Offline title","description":"Offline description","sort_key":"z","deadline":"2026-12-31","deadline_time":"12:34:56.123456789","source":"voice","created_at":123}'; items jsonb:='[{"id":"item-one","title":"First","sort_key":"a"},{"id":"item-two","title":"Second","sort_key":"b"}]'; begin
 -- A failure after the card and first item insertion must roll back every effect.
 begin perform public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000006','template','2026-11-30',jsonb_set(snapshot,'{id}','"failed-card"'),'[{"id":"temporary-item","title":"New","sort_key":"a"},{"id":"collision","title":"Duplicate","sort_key":"b"}]'); raise exception 'collision accepted' using errcode='22000'; exception when unique_violation then null; end;
 if exists(select 1 from public.cards where id='failed-card') or exists(select 1 from public.checklist_items where id='temporary-item') then raise exception 'partial item rollback'; end if;
 -- A collision at the journal stage must also roll back both entities.
 begin perform public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','template','2026-12-14',jsonb_set(snapshot,'{id}','"journal-fail"'),'[{"id":"journal-fail-item","title":"New","sort_key":"a"}]'); raise exception 'journal collision accepted' using errcode='22000'; exception when unique_violation then null; end;
 if exists(select 1 from public.cards where id='journal-fail') or exists(select 1 from public.checklist_items where id='journal-fail-item') then raise exception 'journal rollback'; end if;
 outcome:=public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','template','2026-11-30',snapshot,items); if outcome->>'status'<>'accepted' or outcome->>'card_id'<>'instance-one' then raise exception 'create'; end if;
 outcome:=public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','template','2026-11-30',snapshot,items); if outcome->>'status'<>'accepted' or outcome->>'card_id'<>'instance-one' then raise exception 'retry'; end if;
 outcome:=public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','template','2026-11-30',jsonb_set(snapshot,'{title}','"changed"'),items); if outcome->>'status'<>'conflict' then raise exception 'conflicting UUID'; end if;
 -- A second device proposes other IDs for the same week; report collision, never acknowledge it as accepted.
 outcome:=public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','template','2026-11-30',jsonb_set(snapshot,'{id}','"other-device"'),'[{"id":"other-item","title":"Other","sort_key":"c"}]'); if outcome->>'status'<>'duplicate' or outcome->>'existing_card_id'<>'instance-one' then raise exception 'duplicate'; end if;
 if exists(select 1 from public.cards where id='other-device') or exists(select 1 from public.checklist_items where id='other-item') then raise exception 'duplicate wrote data'; end if;
 outcome:=public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','template','2026-11-30',jsonb_set(snapshot,'{id}','"other-device"'),'[{"id":"other-item","title":"Other","sort_key":"c"}]'); if outcome->>'status'<>'duplicate' or outcome->>'existing_card_id'<>'instance-one' then raise exception 'duplicate retry'; end if;
 begin perform public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','template','2026-12-01',snapshot,items); raise exception 'non monday accepted' using errcode='22000'; exception when invalid_parameter_value then null; end;
 begin perform public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000005','template','2026-12-07',jsonb_set(jsonb_set(snapshot,'{id}','"bad-column"'),'{column_id}','"other-column"'),'[]'); raise exception 'other project accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_create_recurring_instance('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000007','template','2026-12-07',snapshot,items); raise exception 'foreign accepted' using errcode='22000'; exception when insufficient_privilege then null; end;
 outcome:=public.y01_create_recurring_instance('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','template','2026-12-07',jsonb_set(snapshot,'{id}','"instance-two"'),'[]'); if outcome->>'status'<>'accepted' then raise exception 'next week'; end if;
 if not exists(select 1 from public.cards where id='instance-one' and title='Offline title' and description='Offline description' and column_id='source' and sort_key='z' and source='voice' and deadline='2026-12-31' and deadline_time='12:34:56.123456789' and recurrence_id='template' and recurrence_week_start='2026-11-30' and not is_done and done_at is null and carry_count=0 and created_at=123) then raise exception 'incomplete snapshot'; end if;
 if (select count(*) from public.checklist_items where card_id='instance-one' and id in ('item-one','item-two') and not is_done and created_at=123)<>2 then raise exception 'checklist'; end if;
 if not exists(select 1 from public.y02_read_changes(1,1) where revision=2 and event_count=3 and event_index=0 and entity_type='card' and entity_id='instance-one' and data->>'description'='Offline description' and not(data ? 'owner_id')) then raise exception 'card event'; end if;
 if not exists(select 1 from public.y02_read_changes(2,1) where revision=3 and event_count=3 and event_index=1 and entity_type='checklist_item' and data->>'card_id'='instance-one' and data->>'title'='First') then raise exception 'item event'; end if;
 if not exists(select 1 from public.y02_read_changes(3,1) where revision=4 and event_count=3 and event_index=2 and entity_id='item-two') then raise exception 'last item event'; end if;
 if not exists(select 1 from public.y02_read_changes(4,1) where revision=5 and event_count=1 and entity_id='instance-two') then raise exception 'next week event'; end if;
 if exists(select 1 from public.y02_read_changes(5,200)) then raise exception 'unexpected revision'; end if;
end $$;
select set_config('request.jwt.claim.sub','52000000-0000-4000-8000-000000000002',true);
do $$ begin if exists(select 1 from public.y02_read_changes(0,200)) then raise exception 'foreign events'; end if; end $$;
reset role;
do $$ begin
 if (select count(*) from assister_private.y01_operation_receipts)<>3 then raise exception 'failed receipt'; end if;
 if has_function_privilege('anon','public.y01_create_recurring_instance(uuid,uuid,text,date,jsonb,jsonb)','execute') then raise exception 'anon access'; end if;
end $$;
rollback;
select 'Y01_Y02_RECURRING_INSTANCE_OK' as result;

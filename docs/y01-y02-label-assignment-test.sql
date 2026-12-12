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

-- Experimental label assignment for Y01/Y02; NOT a migration. Label creation/normalization remains separate.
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
create function public.y01_assign_label(p_workspace uuid,p_operation uuid,p_card text,p_label text,p_link text,p_assigned boolean) returns jsonb language sql security invoker set search_path = '' as $$ select assister_private.y01_assign_label(p_workspace,p_operation,p_card,p_label,p_link,p_assigned); $$;
revoke all on function public.y01_assign_label(uuid,uuid,text,text,text,boolean) from public,anon,authenticated;
grant execute on function public.y01_assign_label(uuid,uuid,text,text,text,boolean) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project','P','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','col','project','C','custom','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card','col','C','','a',false,0,1,1);
insert into public.labels(workspace_id,owner_id,id,name,normalized_name,created_at,updated_at) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','label','Label','label',1,1);
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
select assister_private.y02_append_changes('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','[{"entity_type":"test","entity_id":"reserved","action":"delete","data":null}]');
set local role authenticated;
do $$ declare outcome jsonb; begin
 begin perform public.y01_assign_label('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000009','card','label','rollback',true); raise exception 'collision accepted' using errcode='22000'; exception when unique_violation then null; end;
 if exists(select 1 from public.card_labels where id='rollback') then raise exception 'rollback failed'; end if;
 outcome:=public.y01_assign_label('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','card','label','link',true); if outcome->>'status'<>'accepted' or outcome->>'link_id'<>'link' then raise exception 'assign'; end if;
 outcome:=public.y01_assign_label('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','card','label','link',true); if outcome->>'link_id'<>'link' then raise exception 'retry'; end if;
 outcome:=public.y01_assign_label('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','card','label','link',false); if outcome->>'status'<>'conflict' then raise exception 'conflict'; end if;
 outcome:=public.y01_assign_label('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','card','label','other',true); if outcome->>'link_id'<>'link' then raise exception 'canonical'; end if;
 outcome:=public.y01_assign_label('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','card','label','other',false); if outcome->>'link_id'<>'link' then raise exception 'detach'; end if;
 outcome:=public.y01_assign_label('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000004','card','label','other',true); if outcome->>'link_id'<>'link' then raise exception 'restore'; end if;
 begin perform public.y01_assign_label('62000000-0000-4000-8000-000000000002','71000000-0000-4000-8000-000000000005','card','label','other',true); raise exception 'foreign accepted' using errcode='22000'; exception when insufficient_privilege then null; end;
 if not exists(select 1 from public.y02_read_changes(1,1) where revision=2 and action='upsert' and entity_type='card_label' and data->>'card_id'='card' and data->>'label_id'='label') then raise exception 'assign event'; end if;
 if not exists(select 1 from public.y02_read_changes(2,1) where revision=3 and action='delete' and entity_id='link' and data is null) then raise exception 'detach event'; end if;
 if not exists(select 1 from public.y02_read_changes(3,1) where revision=4 and action='upsert' and entity_id='link' and data->'deleted_at'='null'::jsonb) then raise exception 'restore event'; end if;
 if exists(select 1 from public.y02_read_changes(4,200)) then raise exception 'duplicate event'; end if;
end $$;
reset role;
do $$ begin if (select count(*) from assister_private.y01_operation_receipts)<>4 then raise exception 'receipt count'; end if; if has_function_privilege('anon','public.y01_assign_label(uuid,uuid,text,text,text,boolean)','execute') then raise exception 'anon'; end if; end $$;
rollback;
select 'Y01_Y02_LABEL_ASSIGNMENT_OK' as result;

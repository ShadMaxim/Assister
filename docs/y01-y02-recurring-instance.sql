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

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

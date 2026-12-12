-- Experimental archived-card return with a revision; NOT a migration.
-- A competing return or a different archived week requires client reconciliation.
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
create function public.y01_return_archived_card(p_workspace uuid,p_operation uuid,p_card text,p_expected_week text,p_target text,p_sort_key text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_return_archived_card(p_workspace,p_operation,p_card,p_expected_week,p_target,p_sort_key);
$$;
revoke all on function public.y01_return_archived_card(uuid,uuid,text,text,text,text) from public,anon,authenticated;
grant execute on function public.y01_return_archived_card(uuid,uuid,text,text,text,text) to authenticated;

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

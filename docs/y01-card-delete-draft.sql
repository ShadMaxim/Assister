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

-- Y01 draft only; requires y01-card-text-draft.sql. Not a migration; do not deploy.
-- The date and time are a single operation to avoid an invalid intermediate state.
create function assister_private.y01_set_card_deadline(
 p_workspace uuid, p_operation uuid, p_card text, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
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
 update public.cards set deadline=case when p_date is null then null else to_char(p_date,'YYYY-MM-DD') end,
 deadline_time=p_time,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null and archived_week_start is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,text) from public, anon, authenticated;
grant execute on function assister_private.y01_set_card_deadline(uuid,uuid,text,date,text) to authenticated;
create function public.y01_set_card_deadline(p_workspace uuid,p_operation uuid,p_card text,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_deadline(p_workspace,p_operation,p_card,p_date,p_time);
$$;
revoke all on function public.y01_set_card_deadline(uuid,uuid,text,date,text) from public, anon, authenticated;
grant execute on function public.y01_set_card_deadline(uuid,uuid,text,date,text) to authenticated;

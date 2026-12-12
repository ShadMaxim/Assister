-- Y01 experiment only; requires y01-card-text-draft.sql. Not a migration.
create function assister_private.y01_move_inbox_card(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_sort text,
 p_change_deadline boolean, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
 v_source text; v_project text;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_column is null or p_sort is null or length(p_sort)=0 or length(p_sort)>10000
    or p_change_deadline is null or (not p_change_deadline and (p_date is not null or p_time is not null))
    or (p_date is null and p_time is not null)
    or (p_time is not null and p_time !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','move_inbox',
   'column',p_column,'sort',p_sort,'change_deadline',p_change_deadline,'date',p_date,'time',p_time);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 select column_id into v_source from public.cards where workspace_id=p_workspace and owner_id=v_uid and id=p_card
  and deleted_at is null and archived_week_start is null for update;
 if not found or v_source is not null then raise exception 'object unavailable' using errcode='P0002'; end if;
 select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid
  and id=p_column and deleted_at is null for update;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project
  and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 update public.cards set column_id=p_column, sort_key=p_sort,
  deadline=case when p_change_deadline then case when p_date is null then null else to_char(p_date,'YYYY-MM-DD') end else deadline end,
  deadline_time=case when p_change_deadline then p_time else deadline_time end,
  updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) from public, anon, authenticated;
grant execute on function assister_private.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) to authenticated;
create function public.y01_move_inbox_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_sort text,p_change_deadline boolean,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_move_inbox_card(p_workspace,p_operation,p_card,p_column,p_sort,p_change_deadline,p_date,p_time);
$$;
revoke all on function public.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) from public, anon, authenticated;
grant execute on function public.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text) to authenticated;

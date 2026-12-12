-- Y01 draft only; requires y01-card-text-draft.sql. Not a migration; do not deploy.
create function assister_private.y01_move_card(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_sort text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_source text; v_project text; v_target_project text;
begin
 -- Serialize participating operations on this workspace before receipts and data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_column is null or p_sort is null or length(p_sort)=0 or length(p_sort)>10000 then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','move','column',p_column,'sort',p_sort);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 -- Lock the card and the relevant columns before checking their state.
 select column_id into v_source from public.cards
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card
   and deleted_at is null and archived_week_start is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 -- A board move stays in the same project. Moving an inbox card is a separate action.
 if v_source is null then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id in (v_source,p_column)
 order by id for update;
 select project_id into v_project from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id=v_source and deleted_at is null;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 select project_id into v_target_project from public.board_columns
 where workspace_id=p_workspace and owner_id=v_uid and id=p_column and deleted_at is null;
 if not found or v_project <> v_target_project then raise exception 'destination unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project
   and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 update public.cards set column_id=p_column, sort_key=p_sort,
 updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null and archived_week_start is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_move_card(uuid,uuid,text,text,text) from public, anon, authenticated;
grant execute on function assister_private.y01_move_card(uuid,uuid,text,text,text) to authenticated;
create function public.y01_move_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_sort text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_move_card(p_workspace,p_operation,p_card,p_column,p_sort);
$$;
revoke all on function public.y01_move_card(uuid,uuid,text,text,text) from public, anon, authenticated;
grant execute on function public.y01_move_card(uuid,uuid,text,text,text) to authenticated;

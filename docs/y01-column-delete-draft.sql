-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
-- The move list must contain every non-deleted card, including archived cards.
create function assister_private.y01_delete_column(p_workspace uuid,p_operation uuid,p_column text,p_target text,p_moves jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_project text; v_count integer; v_moved integer; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_column is null or length(p_column)=0 or length(p_column)>512 or p_target is null or length(p_target)=0 or length(p_target)>512 or p_moves is null or jsonb_typeof(p_moves)<>'array' then raise exception 'invalid operation' using errcode='22023'; end if;
 if jsonb_array_length(p_moves)>10000 or exists(select 1 from jsonb_array_elements(p_moves) x where jsonb_typeof(x)<>'object' or jsonb_typeof(x->'id') is distinct from 'string' or jsonb_typeof(x->'sort_key') is distinct from 'string' or length(x->>'id') not between 1 and 512 or length(trim(x->>'sort_key'))=0 or length(x->>'sort_key')>10000 or (x - 'id' - 'sort_key') <> '{}'::jsonb) or (select count(distinct x->>'id') from jsonb_array_elements(p_moves) x) <> jsonb_array_length(p_moves) then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','column','id',p_column,'action','delete','target',p_target,'moves',p_moves);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=p_column and kind='custom' and deleted_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=p_target and project_id=v_project and kind='later' and deleted_at is null for update;
 if not found or (select count(*) from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and project_id=v_project and kind='later' and deleted_at is null)<>1 then raise exception 'object unavailable' using errcode='P0002'; end if;
 select count(*) into v_count from public.cards where workspace_id=p_workspace and owner_id=v_uid and column_id=p_column and deleted_at is null;
 if v_count<>jsonb_array_length(p_moves) then raise exception 'card list changed' using errcode='P0002'; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 update public.cards c set column_id=p_target,sort_key=x.item->>'sort_key',updated_at=v_now from jsonb_array_elements(p_moves) x(item) where c.workspace_id=p_workspace and c.owner_id=v_uid and c.column_id=p_column and c.deleted_at is null and c.id=x.item->>'id';
 get diagnostics v_moved = row_count;
 if v_moved<>v_count then raise exception 'card list changed' using errcode='P0002'; end if;
 update public.board_columns set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_column;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_delete_column(uuid,uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function assister_private.y01_delete_column(uuid,uuid,text,text,jsonb) to authenticated;
create function public.y01_delete_column(p_workspace uuid,p_operation uuid,p_column text,p_target text,p_moves jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_delete_column(p_workspace,p_operation,p_column,p_target,p_moves); $$;
revoke all on function public.y01_delete_column(uuid,uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function public.y01_delete_column(uuid,uuid,text,text,jsonb) to authenticated;

-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
create function assister_private.y01_delete_project(p_workspace uuid,p_operation uuid,p_project text)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','delete');
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if; return v_outcome;
 end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 update public.projects set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null and archived_at is not null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 update public.cards set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and deleted_at is null and column_id in (select id from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and project_id=p_project);
 update public.board_columns set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and owner_id=v_uid and project_id=p_project and deleted_at is null;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_delete_project(uuid,uuid,text) from public,anon,authenticated;
grant execute on function assister_private.y01_delete_project(uuid,uuid,text) to authenticated;
create function public.y01_delete_project(p_workspace uuid,p_operation uuid,p_project text) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_delete_project(p_workspace,p_operation,p_project); $$;
revoke all on function public.y01_delete_project(uuid,uuid,text) from public,anon,authenticated;
grant execute on function public.y01_delete_project(uuid,uuid,text) to authenticated;

-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_set_project_field(p_workspace uuid,p_operation uuid,p_project text,p_field text,p_value jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_project is null or length(p_project)=0 or length(p_project)>512 or p_field is null or p_value is null or not (
  (p_field='color' and jsonb_typeof(p_value)='string' and (p_value #>> '{}') in ('green','blue','yellow','pink','violet','teal')) or
  (p_field='is_pinned' and jsonb_typeof(p_value)='boolean')) then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','project','id',p_project,'action','set','field',p_field,'value',p_value);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 update public.projects set color=case when p_field='color' then p_value #>> '{}' else color end,
  is_pinned=case when p_field='is_pinned' then (p_value #>> '{}')::boolean else is_pinned end,
  updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','project','entity_id',p_project,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.projects t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_project));
 return 'accepted';
end $$;

create or replace function assister_private.y01_set_column_field(p_workspace uuid,p_operation uuid,p_column text,p_field text,p_value text)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_project text; v_kind text;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_column is null or length(p_column)=0 or length(p_column)>512 or p_field is null or p_field not in ('title','sort_key') or p_value is null or length(trim(p_value))=0 or length(p_value)>10000 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','column','id',p_column,'action','set','field',p_field,'value',p_value);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 select project_id,kind into v_project,v_kind from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=p_column and deleted_at is null for update;
 if not found or (p_field='sort_key' and v_kind<>'custom') then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 update public.board_columns set title=case when p_field='title' then p_value else title end,sort_key=case when p_field='sort_key' then p_value else sort_key end,updated_at=(extract(epoch from statement_timestamp())*1000)::bigint where workspace_id=p_workspace and owner_id=v_uid and id=p_column;
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','column','entity_id',p_column,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.board_columns t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_column));
 return 'accepted';
end $$;

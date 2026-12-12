-- Experimental Y01/Y02 integration; NOT a migration.
create or replace function assister_private.y01_create_comment(p_workspace uuid,p_operation uuid,p_id text,p_card text,p_text text,p_created bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_column text; v_project text; v_now bigint;
begin
 -- Serialize participating operations for this workspace before touching receipts or data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_card is null or length(p_card)=0 or length(p_card)>512 or p_text is null or length(trim(p_text))=0 or length(p_text)>10000 or p_created is null or p_created<0 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request := jsonb_build_object('version',1,'entity','comment','id',p_id,'action','create','card',p_card,'text',p_text,'created_at',p_created);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if; return v_outcome;
 end if;
 select column_id into v_column from public.cards where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null and archived_week_start is null for update;
 if not found or v_column is null then raise exception 'object unavailable' using errcode='P0002'; end if;
 select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid and id=v_column and deleted_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.card_comments(workspace_id,owner_id,id,card_id,text,author_id,created_at,updated_at) values(p_workspace,v_uid,p_id,p_card,p_text,'local',p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','comment','entity_id',p_id,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.card_comments t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_id));
 return 'accepted';
end $$;

create or replace function assister_private.y01_create_column(p_workspace uuid,p_operation uuid,p_id text,p_project text,p_title text,p_sort text,p_created bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_project is null or length(p_project)=0 or length(p_project)>512 or p_title is null or length(trim(p_title))=0 or length(p_title)>10000 or p_sort is null or length(trim(p_sort))=0 or length(p_sort)>10000 or p_created is null or p_created<0 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','column','id',p_id,'action','create','project',p_project,'title',p_title,'sort',p_sort,'created_at',p_created);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=p_project and deleted_at is null and archived_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values(p_workspace,v_uid,p_id,p_project,p_title,'custom',p_sort,p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,(select jsonb_build_array(jsonb_build_object('entity_type','column','entity_id',p_id,'action','upsert','data',to_jsonb(t)-'workspace_id'-'owner_id')) from public.board_columns t where t.workspace_id=p_workspace and t.owner_id=v_uid and t.id=p_id));
 return 'accepted';
end $$;

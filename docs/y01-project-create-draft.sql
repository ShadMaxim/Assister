-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
create function assister_private.y01_create_project(p_workspace uuid,p_operation uuid,p_id text,p_name text,p_sort text,p_color text,p_pinned boolean,p_created bigint,p_columns jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_column jsonb; v_now bigint;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_id is null or length(p_id)=0 or length(p_id)>512 or p_name is null or length(trim(p_name))=0 or length(p_name)>10000 or p_sort is null or length(p_sort)=0 or length(p_sort)>10000 or p_color is null or p_color not in ('green','blue','yellow','pink','violet','teal') or p_pinned is null or p_created is null or p_created<0 or p_columns is null or jsonb_typeof(p_columns)<>'array' then raise exception 'invalid operation' using errcode='22023'; end if;
 if jsonb_array_length(p_columns)<>3 then raise exception 'invalid operation' using errcode='22023'; end if;
 if exists(select 1 from jsonb_array_elements(p_columns) c where jsonb_typeof(c)<>'object' or jsonb_typeof(c->'id') is distinct from 'string' or jsonb_typeof(c->'title') is distinct from 'string' or jsonb_typeof(c->'kind') is distinct from 'string' or jsonb_typeof(c->'sort_key') is distinct from 'string' or length(c->>'id') not between 1 and 512 or length(trim(c->>'title')) not between 1 and 10000 or length(c->>'sort_key') not between 1 and 10000 or c->>'kind' not in ('current_week','next_week','later')) then raise exception 'invalid operation' using errcode='22023'; end if;
 if (select count(distinct c->>'id') from jsonb_array_elements(p_columns) c)<>3 or (select count(distinct c->>'kind') from jsonb_array_elements(p_columns) c)<>3 then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','project','id',p_id,'action','create','name',p_name,'sort',p_sort,'color',p_color,'pinned',p_pinned,'created_at',p_created,'columns',p_columns);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,color,created_at,updated_at) values(p_workspace,v_uid,p_id,p_name,p_sort,p_pinned,p_color,p_created,v_now) on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 for v_column in select value from jsonb_array_elements(p_columns) loop
  insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values(p_workspace,v_uid,v_column->>'id',p_id,v_column->>'title',v_column->>'kind',v_column->>'sort_key',p_created,v_now) on conflict(workspace_id,id) do nothing;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 end loop;
 return 'accepted';
end $$;
revoke all on function assister_private.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) from public,anon,authenticated;
grant execute on function assister_private.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) to authenticated;
create function public.y01_create_project(p_workspace uuid,p_operation uuid,p_id text,p_name text,p_sort text,p_color text,p_pinned boolean,p_created bigint,p_columns jsonb) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_create_project(p_workspace,p_operation,p_id,p_name,p_sort,p_color,p_pinned,p_created,p_columns); $$;
revoke all on function public.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) from public,anon,authenticated;
grant execute on function public.y01_create_project(uuid,uuid,text,text,text,text,boolean,bigint,jsonb) to authenticated;

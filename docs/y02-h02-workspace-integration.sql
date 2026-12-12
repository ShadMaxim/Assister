-- Experimental H02/Y02 integration. NOT a migration and not deployed.
-- The revision is appended in the same transaction only when H02 changes a workspace.
create or replace function assister_private.ensure_personal_workspace(p_time_zone text)
returns table(workspace_id uuid, time_zone text)
language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid();
 v_workspace public.workspaces%rowtype;
 v_changed boolean := false;
begin
 if v_uid is null or not exists (
   select 1 from auth.users u where u.id=v_uid and u.email_confirmed_at is not null
     and coalesce(u.is_anonymous,false)=false
 ) then raise exception 'A confirmed account is required' using errcode='42501'; end if;
 if p_time_zone is null or not exists(select 1 from pg_catalog.pg_timezone_names z where z.name=p_time_zone)
 then raise exception 'Invalid time zone' using errcode='22023'; end if;
 insert into public.workspaces as w(owner_id,time_zone) values(v_uid,p_time_zone)
 on conflict(owner_id) do nothing returning w.* into v_workspace;
 if found then
  v_changed:=true;
 else
  select w.* into strict v_workspace from public.workspaces w where w.owner_id=v_uid for update;
  if v_workspace.time_zone is null then
   update public.workspaces w set time_zone=p_time_zone where w.id=v_workspace.id returning w.* into v_workspace;
   v_changed:=true;
  end if;
 end if;
 if v_changed then
  perform assister_private.y02_append_changes(v_workspace.id,pg_catalog.gen_random_uuid(),
   jsonb_build_array(jsonb_build_object('entity_type','workspace','entity_id',v_workspace.id::text,
      'action','upsert','data',to_jsonb(v_workspace)-'owner_id')));
 end if;
 return query select v_workspace.id,v_workspace.time_zone;
end $$;

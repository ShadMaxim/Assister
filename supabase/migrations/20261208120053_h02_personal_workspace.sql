-- H02: create a confirmed user's personal workspace exactly once.
alter table public.workspaces add column time_zone text;

-- Workspace creation is exclusively handled by the checked function below.
revoke insert on public.workspaces from authenticated;

create schema if not exists assister_private;
revoke all on schema assister_private from public, anon, authenticated;
grant usage on schema assister_private to authenticated;

create function assister_private.ensure_personal_workspace(p_time_zone text)
returns table(workspace_id uuid, time_zone text)
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user_id uuid := auth.uid();
begin
  if v_user_id is null or not exists (
    select 1 from auth.users u
    where u.id = v_user_id and u.email_confirmed_at is not null
      and coalesce(u.is_anonymous, false) = false
  ) then
    raise exception 'A confirmed account is required' using errcode = '42501';
  end if;
  if p_time_zone is null or not exists (
    select 1 from pg_catalog.pg_timezone_names z where z.name = p_time_zone
  ) then
    raise exception 'Invalid time zone' using errcode = '22023';
  end if;
  return query
    insert into public.workspaces as w (owner_id, time_zone)
    values (v_user_id, p_time_zone)
    on conflict (owner_id) do update
      set time_zone = coalesce(w.time_zone, excluded.time_zone)
    returning w.id, w.time_zone;
end;
$$;
revoke all on function assister_private.ensure_personal_workspace(text) from public, anon, authenticated;
grant execute on function assister_private.ensure_personal_workspace(text) to authenticated;

create function public.ensure_personal_workspace(p_time_zone text)
returns table(workspace_id uuid, time_zone text)
language sql
security invoker
set search_path = ''
as $$
  select * from assister_private.ensure_personal_workspace(p_time_zone);
$$;
revoke all on function public.ensure_personal_workspace(text) from public, anon, authenticated;
grant execute on function public.ensure_personal_workspace(text) to authenticated;

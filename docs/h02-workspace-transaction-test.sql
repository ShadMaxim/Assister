begin;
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
insert into auth.users(id, email_confirmed_at) values
 ('81818181-aaaa-4aaa-8aaa-818181818181', now()),
 ('82828282-bbbb-4bbb-8bbb-828282828282', now()),
 ('83838383-cccc-4ccc-8ccc-838383838383', null);
insert into public.workspaces(id, owner_id) values
 ('84848484-aaaa-4aaa-8aaa-848484848484', '82828282-bbbb-4bbb-8bbb-828282828282');
set local role authenticated;
select set_config('request.jwt.claim.sub','81818181-aaaa-4aaa-8aaa-818181818181',true);
do $$ declare a uuid; b uuid; z text; begin
 select workspace_id, time_zone into a,z from public.ensure_personal_workspace('Europe/Minsk');
 if a is null or z <> 'Europe/Minsk' then raise exception 'first call failed'; end if;
 select workspace_id, time_zone into b,z from public.ensure_personal_workspace('Europe/Berlin');
 if a <> b or z <> 'Europe/Minsk' then raise exception 'retry changed workspace or timezone'; end if;
 begin perform * from public.ensure_personal_workspace('invalid/timezone'); raise exception 'invalid timezone accepted'; exception when invalid_parameter_value then null; end;
 begin insert into public.workspaces(owner_id) values ('81818181-aaaa-4aaa-8aaa-818181818181'); raise exception 'direct insert accepted'; exception when insufficient_privilege then null; end;
end $$;
select set_config('request.jwt.claim.sub','82828282-bbbb-4bbb-8bbb-828282828282',true);
do $$ declare a uuid; z text; begin
 select workspace_id, time_zone into a,z from public.ensure_personal_workspace('Europe/Berlin');
 if a <> '84848484-aaaa-4aaa-8aaa-848484848484'::uuid or z <> 'Europe/Berlin' then raise exception 'existing workspace initialization failed'; end if;
 if (select count(*) from public.workspaces) <> 1 then raise exception 'isolation failed'; end if;
end $$;
select set_config('request.jwt.claim.sub','83838383-cccc-4ccc-8ccc-838383838383',true);
do $$ begin begin perform * from public.ensure_personal_workspace('Europe/Minsk'); raise exception 'unconfirmed account accepted'; exception when insufficient_privilege then null; end; end $$;
reset role;
rollback;
select 'H02_SQL_OK' as result;

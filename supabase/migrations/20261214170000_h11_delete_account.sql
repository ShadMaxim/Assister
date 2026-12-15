-- Opaque receipts survive the account cascade. Settled rows contain no user/session IDs.
create table assister_private.h11_requests (
  digest bytea primary key,
  owner_id uuid references auth.users(id) on delete set null,
  original_session uuid,
  started timestamptz not null default clock_timestamp(),
  outcome text not null default 'pending' check (outcome in ('pending','deleted','cancelled'))
);
alter table assister_private.h11_requests enable row level security;
revoke all on assister_private.h11_requests from public, anon, authenticated, service_role;

-- Only the Edge function can supply identity and session IDs verified by Auth.
create function assister_private.h11_request(action text, ticket uuid, account uuid, sid uuid)
returns text language plpgsql security definer set search_path = '' as $$
declare
  key_hash bytea := sha256(uuid_send(ticket));
  r assister_private.h11_requests%rowtype;
begin
  if ticket is null then return 'invalid'; end if;
  if action = 'prepare' then
    if not exists (select from auth.sessions where user_id = account and id = sid
        and (not_after is null or not_after > clock_timestamp())) then return 'invalid'; end if;
    -- Recoverable cancelled requests need no identity. Keep only the receipt hash.
    update assister_private.h11_requests set owner_id=null,original_session=null,outcome='cancelled'
      where outcome = 'pending' and started < clock_timestamp() - interval '5 minutes';
    insert into assister_private.h11_requests(digest,owner_id,original_session)
      values(key_hash,account,sid);
    return 'ready';
  end if;
  select * into r from assister_private.h11_requests where digest = key_hash for update;
  if not found then return 'unknown'; end if;
  if r.outcome <> 'pending' then return r.outcome; end if;
  -- Resolution competes with commit for the same row. Never accept a late commit.
  if action = 'resolve' or clock_timestamp() >= r.started + interval '5 minutes' then
    update assister_private.h11_requests set owner_id=null,original_session=null,outcome='cancelled'
      where digest = key_hash;
    return 'cancelled';
  end if;
  if action is distinct from 'commit' or account is distinct from r.owner_id or account is null
     or sid = r.original_session then return 'invalid'; end if;
  perform 1 from auth.sessions where user_id=account and id=r.original_session
    and (not_after is null or not_after > clock_timestamp()) for update;
  if not found then return 'invalid'; end if;
  perform 1 from auth.sessions where user_id=account and id=sid and created_at >= r.started
    and (not_after is null or not_after > clock_timestamp()) for update;
  if not found or clock_timestamp() >= r.started + interval '5 minutes' then return 'invalid'; end if;
  update assister_private.h11_requests set owner_id=null,original_session=null,outcome='deleted'
    where digest=key_hash;
  -- Remove identifiers of any abandoned challenges for this user as well.
  update assister_private.h11_requests set owner_id=null,original_session=null,outcome='cancelled'
    where owner_id=account;
  delete from auth.users where id=account;
  if not found or exists(select from auth.sessions where user_id=account) then
    raise exception 'account removal incomplete';
  end if;
  return 'deleted';
end $$;
revoke all on function assister_private.h11_request from public,anon,authenticated;
grant usage on schema assister_private to service_role;
grant execute on function assister_private.h11_request to service_role;

create function public.h11_request(action text, ticket uuid, account uuid, sid uuid)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.h11_request(action,ticket,account,sid)
$$;
revoke all on function public.h11_request from public,anon,authenticated;
grant execute on function public.h11_request to service_role;

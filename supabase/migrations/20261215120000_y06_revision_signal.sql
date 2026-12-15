-- Only a wake-up. Revisions and user content stay in the authenticated RPCs.
create policy y06_receive_own_revision on realtime.messages
for select to authenticated
using (extension = 'broadcast' and realtime.topic() = 'sync:' || (select auth.uid())::text);

create function assister_private.y06_signal_revision() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if new.last_revision > 0 and (tg_op = 'INSERT' or new.last_revision > old.last_revision) then
    perform realtime.send('{}'::jsonb, 'revision', 'sync:' || new.owner_id::text, true);
  end if;
  return new;
exception when others then
  -- A temporary Realtime outage must not roll back a board edit.
  raise warning 'y06 signal unavailable (%)', sqlstate;
  return new;
end;
$$;
revoke all on function assister_private.y06_signal_revision() from public, anon, authenticated;
create trigger y06_revision_signal after insert or update of last_revision
on assister_private.y02_revision_heads for each row
execute function assister_private.y06_signal_revision();

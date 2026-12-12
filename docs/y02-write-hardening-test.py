#!/usr/bin/env python3
"""Check write hardening against actual RLS and handlers; all changes roll back."""
import pathlib
import subprocess
import tempfile
import uuid

root = pathlib.Path(__file__).resolve().parents[1]
a, b, c, workspace_a, workspace_b, operation, other_op = (str(uuid.uuid4()) for _ in range(7))
extra_role = 'y02_probe_' + uuid.uuid4().hex
source = (root / 'docs/y01-card-text-draft.sql').read_text()
source += (root / 'docs/y02-revision-draft.sql').read_text()
source += (root / 'docs/y02-card-text-integration.sql').read_text()
source += (root / 'docs/y02-h02-workspace-integration.sql').read_text()
hardening = (root / 'docs/y02-write-hardening-draft.sql').read_text()
guard_probe = hardening.replace('do $$', 'create function pg_temp.y02_hardening_probe() returns void language plpgsql as $probe$', 1).replace('end $$;', 'end $probe$;', 1)
sql = f'''begin; set local lock_timeout='3s'; set local statement_timeout='60s';
{source}
insert into auth.users(id,email_confirmed_at,is_anonymous) values ('{a}',now(),false),('{b}',now(),false),('{c}',now(),false);
insert into public.workspaces(id,owner_id,time_zone) values ('{workspace_a}','{a}','UTC'),('{workspace_b}','{b}','UTC');
insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values
 ('{workspace_a}','{a}','card-a','Before A','','a',false,0,1,1),('{workspace_b}','{b}','card-b','Before B','','a',false,0,1,1);
{guard_probe}
do $$ begin
 begin perform pg_temp.y02_hardening_probe(); raise exception 'unsafe hardening unexpectedly ran';
 exception when sqlstate '0A000' then null; end;
end $$;
-- Inherited column grants must make the whole hardening operation fail closed.
do $$ declare blocked boolean:=false; message text; begin
 begin
  execute 'create role {extra_role} nologin';
  execute 'grant update(title) on public.cards to {extra_role}';
  execute 'grant {extra_role} to authenticated';
  perform set_config('assister.y02_hardening_test','rollback-only',true);
  begin perform pg_temp.y02_hardening_probe();
  exception when insufficient_privilege then
   get stacked diagnostics message = message_text;
   if message not like 'remaining column UPDATE privilege for authenticated on %' then raise; end if;
   blocked:=true;
  end;
  if not blocked then raise exception 'inherited grant not detected'; end if;
  raise exception 'rollback fixture' using errcode='Z0002';
 exception when sqlstate 'Z0002' then null; end;
 if exists(select 1 from pg_roles where rolname='{extra_role}') then raise exception 'temporary role remains'; end if;
end $$;
-- Extra direct and PUBLIC column-level permissions must not survive hardening.
grant update(title), insert(title) on public.cards to public;
set local assister.y02_hardening_test='rollback-only';
{hardening}
set local role authenticated;
select set_config('request.jwt.claim.sub','{a}',true);
do $$ begin
 if (select count(*) from public.cards)<>1 or not exists(select 1 from public.cards where id='card-a') then raise exception 'owner select or RLS failed'; end if;
 begin update public.cards set title='direct' where id='card-a'; raise exception 'direct update accepted';
 exception when insufficient_privilege then null; end;
 begin insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at)
  values ('{workspace_a}','{a}','direct','direct','','z',false,0,1,1); raise exception 'direct insert accepted';
 exception when insufficient_privilege then null; end;
 begin delete from public.cards where id='card-a'; raise exception 'direct delete accepted';
 exception when insufficient_privilege then null; end;
 begin update public.workspaces set time_zone='Europe/Minsk' where id='{workspace_a}'; raise exception 'direct workspace update accepted';
 exception when insufficient_privilege then null; end;
 begin delete from public.workspaces where id='{workspace_a}'; raise exception 'direct workspace delete accepted';
 exception when insufficient_privilege then null; end;
 if public.y01_set_card_text('{workspace_a}','{operation}','card-a','title','After A')<>'accepted'
 or public.y01_set_card_text('{workspace_a}','{operation}','card-a','title','After A')<>'accepted'
 then raise exception 'authorized handler failed'; end if;
 begin perform public.y01_set_card_text('{workspace_b}','{other_op}','card-b','title','Forbidden');
  raise exception 'foreign handler accepted';
 exception when insufficient_privilege then null; end;
end $$;
select set_config('request.jwt.claim.sub','{c}',true);
do $$ begin if (select count(*) from public.ensure_personal_workspace('Europe/Minsk'))<>1 then raise exception 'H02 failed after revocation'; end if; end $$;
reset role;
do $$ begin
 if not exists(select 1 from public.cards where workspace_id='{workspace_a}' and id='card-a' and title='After A')
 or not exists(select 1 from public.cards where workspace_id='{workspace_b}' and id='card-b' and title='Before B')
 or (select count(*) from assister_private.y02_revision_events where owner_id='{a}')<>1
 or not exists(select 1 from assister_private.y02_revision_events where owner_id='{a}' and revision=1 and data->>'title'='After A')
 or (select count(*) from assister_private.y02_revision_events where owner_id='{c}' and entity_type='workspace')<>1
 then raise exception 'journal or isolation failed after hardening'; end if;
end $$;
set local role anon;
do $$ begin
 begin perform public.ensure_personal_workspace('UTC'); raise exception 'anonymous RPC accepted';
 exception when insufficient_privilege then null; end;
 begin perform count(*) from public.cards; raise exception 'anonymous select accepted';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
rollback;
select 'Y02_WRITE_HARDENING_OK' as result;'''
with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
    file.write(sql)
    path = pathlib.Path(file.name)
try:
    result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                            cwd=root, text=True, capture_output=True, timeout=90)
    if result.returncode or 'Y02_WRITE_HARDENING_OK' not in result.stdout:
        raise RuntimeError('Write hardening test failed\n' + result.stderr[-2500:] + '\n' + result.stdout[-2500:])
    print('Y02_WRITE_HARDENING_OK')
    print('Y02_WRITE_HARDENING_ROLLED_BACK')
finally:
    path.unlink(missing_ok=True)

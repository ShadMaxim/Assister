#!/usr/bin/env python3
"""Exercise experimental H02/Y02 integration inside a transaction that always rolls back."""
import pathlib
import subprocess
import tempfile
import uuid

root = pathlib.Path(__file__).resolve().parents[1]
a, b, c, anonymous_user = (str(uuid.uuid4()) for _ in range(4))
existing = str(uuid.uuid4())
source = (root / 'docs/y02-revision-draft.sql').read_text()
source += (root / 'docs/y02-h02-workspace-integration.sql').read_text()
sql = f'''begin; set local statement_timeout='40s';
{source}
insert into auth.users(id,email_confirmed_at,is_anonymous) values
 ('{a}',now(),false),('{b}',now(),false),('{c}',now(),false),('{anonymous_user}',now(),true);
insert into public.workspaces(id,owner_id,time_zone) values ('{existing}','{c}',null);
do $$
declare w uuid; zone text; original bigint;
begin
 perform set_config('request.jwt.claim.sub','{a}',true);
 select x.workspace_id,x.time_zone into w,zone from assister_private.ensure_personal_workspace('Europe/Minsk') x;
 if w is null or zone<>'Europe/Minsk' then raise exception 'initial creation failed'; end if;
 if (select count(*) from assister_private.y02_revision_events where owner_id='{a}')<>1
 or not exists(select 1 from assister_private.y02_revision_events where owner_id='{a}' and revision=1 and workspace_id=w
    and entity_type='workspace' and entity_id=w::text and action='upsert' and data->>'time_zone'='Europe/Minsk' and not (data ? 'owner_id'))
 then raise exception 'initial revision missing'; end if;
 select last_revision into original from assister_private.y02_revision_heads where owner_id='{a}';
 if (select x.workspace_id from assister_private.ensure_personal_workspace('UTC') x)<>w
 or (select x.time_zone from assister_private.ensure_personal_workspace('UTC') x)<>'Europe/Minsk'
 or (select last_revision from assister_private.y02_revision_heads where owner_id='{a}')<>original
 then raise exception 'repeat changed workspace or revision'; end if;
 begin
  perform assister_private.ensure_personal_workspace('not-a-time-zone');
  raise exception 'invalid timezone accepted';
 exception when sqlstate '22023' then null; end;
 perform set_config('request.jwt.claim.sub','{anonymous_user}',true);
 begin
  perform assister_private.ensure_personal_workspace('UTC');
  raise exception 'anonymous user accepted';
 exception when sqlstate '42501' then null; end;
 if has_function_privilege('anon','public.ensure_personal_workspace(text)','execute')
 or not has_function_privilege('authenticated','public.ensure_personal_workspace(text)','execute')
 then raise exception 'incorrect function privileges'; end if;
end $$;
create function pg_temp.y02_fail_h02_event() returns trigger language plpgsql as $$
begin if new.owner_id in ('{b}','{c}') then raise exception 'injected' using errcode='Z0001'; end if; return new; end $$;
create trigger y02_h02_fail before insert on assister_private.y02_revision_events for each row execute function pg_temp.y02_fail_h02_event();
do $$ begin
 perform set_config('request.jwt.claim.sub','{b}',true);
 begin
  perform assister_private.ensure_personal_workspace('UTC');
  raise exception 'failed event unexpectedly accepted';
 exception when sqlstate 'Z0001' then null; end;
 if exists(select 1 from public.workspaces where owner_id='{b}') or exists(select 1 from assister_private.y02_revision_heads where owner_id='{b}')
 then raise exception 'partial workspace creation'; end if;
 perform set_config('request.jwt.claim.sub','{c}',true);
 begin
  perform assister_private.ensure_personal_workspace('UTC');
  raise exception 'failed event unexpectedly accepted';
 exception when sqlstate 'Z0001' then null; end;
 if not exists(select 1 from public.workspaces where id='{existing}' and time_zone is null)
 or exists(select 1 from assister_private.y02_revision_heads where owner_id='{c}')
 then raise exception 'partial timezone change'; end if;
end $$;
drop trigger y02_h02_fail on assister_private.y02_revision_events;
do $$ declare result_id uuid; begin
 perform set_config('request.jwt.claim.sub','{c}',true);
 select x.workspace_id into result_id from assister_private.ensure_personal_workspace('UTC') x;
 if result_id<>'{existing}'::uuid
 or not exists(select 1 from public.workspaces where id='{existing}' and time_zone='UTC')
 or not exists(select 1 from assister_private.y02_revision_events where owner_id='{c}' and revision=1 and data->>'time_zone'='UTC')
 then raise exception 'timezone revision failed'; end if;
end $$;
set local role authenticated;
select set_config('request.jwt.claim.sub','{a}',true);
do $$ begin if (select count(*) from public.ensure_personal_workspace('UTC'))<>1 then raise exception 'authenticated wrapper failed'; end if; end $$;
reset role;
rollback;
select 'Y02_H02_WORKSPACE_TRANSACTION_OK' as result;'''
with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
    file.write(sql)
    path = pathlib.Path(file.name)
try:
    result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                            cwd=root, text=True, capture_output=True, timeout=60)
    if result.returncode or 'Y02_H02_WORKSPACE_TRANSACTION_OK' not in result.stdout:
        raise RuntimeError('H02/Y02 test failed\n' + result.stderr[-2500:] + '\n' + result.stdout[-2500:])
    print('Y02_H02_WORKSPACE_TRANSACTION_OK')
    print('Y02_H02_WORKSPACE_ROLLED_BACK')
finally:
    path.unlink(missing_ok=True)

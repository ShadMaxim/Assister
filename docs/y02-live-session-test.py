#!/usr/bin/env python3
"""Historical Y02 live test of the experimental journal; superseded by y02-live-journal-test.py.

Since migration 20261212200000_y01_operations the real public.y02_read_changes exists, so this
script no longer installs its isolated fixture. run_client stays in use by y02-live-local-tls-smoke.py.
"""
import getpass
import json
import os
import pathlib
import re
import signal
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
import uuid
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
BASE = 'https://kfypwcxtlcydqnyvdxvk.supabase.co'
KEY = 'sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo'


def api(path, body, token=None):
    headers = {'apikey': KEY, 'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    request = urllib.request.Request(BASE + path, data=json.dumps(body).encode(), headers=headers, method='POST')
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.status, json.loads(response.read())
    except urllib.error.HTTPError as error:
        try:
            body = json.loads(error.read(4096))
            code = body.get('error_code', body.get('code')) if isinstance(body, dict) else None
            safe_code = code if isinstance(code, str) and re.fullmatch(r'[A-Za-z0-9_]{1,60}', code) else None
        except (ValueError, UnicodeDecodeError):
            safe_code = None
        return error.code, {'error_code': safe_code} if safe_code else None


def login(label):
    email = input('Email тестового аккаунта ' + label + ': ').strip()
    password = getpass.getpass('Пароль (при вводе не отображается): ')
    status, data = api('/auth/v1/token?grant_type=password', {'email': email, 'password': password})
    password = None
    if status != 200 or not isinstance(data, dict):
        suffix = ' (' + data['error_code'] + ')' if isinstance(data, dict) and data.get('error_code') else ''
        raise RuntimeError(f'Test account {label} sign-in failed: HTTP {status}' + suffix)
    user = str(uuid.UUID(data['user']['id']))
    token = data['access_token']
    if not isinstance(token, str) or not token:
        raise RuntimeError(f'Test account {label} returned no session')
    return user, token


def build_setup(schema, user_a, user_b, workspace_a, workspace_b):
    for value in (user_a, user_b, workspace_a, workspace_b):
        if str(uuid.UUID(value)) != value:
            raise ValueError('Noncanonical UUID')
    if not re.fullmatch(r'y02_live_[0-9a-f]{32}', schema):
        raise ValueError('Invalid isolated schema')
    source = (ROOT / 'docs/y02-revision-draft.sql').read_text().replace('assister_private', schema)
    op_a, op_b, op_c = (str(uuid.uuid4()) for _ in range(3))
    return f'''begin;
{source}
insert into {schema}.y02_revision_heads(owner_id,last_revision) values ('{user_a}',3),('{user_b}',1);
insert into {schema}.y02_revision_events(owner_id,revision,workspace_id,operation_id,event_index,event_count,entity_type,entity_id,action,data) values
 ('{user_a}',1,'{workspace_a}','{op_a}',0,2,'card','test-a-first','upsert','{{"title":"A1"}}'::jsonb),
 ('{user_a}',2,'{workspace_a}','{op_a}',1,2,'card','test-a-second','upsert','{{"title":"A2"}}'::jsonb),
 ('{user_a}',3,'{workspace_a}','{op_b}',0,1,'card','test-a-deleted','delete',null),
 ('{user_b}',1,'{workspace_b}','{op_c}',0,1,'card','test-b-only','upsert','{{"title":"B"}}'::jsonb);
notify pgrst, 'reload schema';
commit; select 'Y02_LIVE_SETUP_OK' as result;'''


def build_cleanup(schema):
    if not re.fullmatch(r'y02_live_[0-9a-f]{32}', schema):
        raise ValueError('Invalid isolated schema')
    return f'''begin;
do $$ begin
 if exists (select 1 from pg_proc p where p.oid=to_regprocedure('public.y02_read_changes(bigint,integer)')
            and position('{schema}.y02_read_changes' in pg_get_functiondef(p.oid))>0) then
   execute 'drop function public.y02_read_changes(bigint,integer)';
 end if;
end $$;
drop schema if exists {schema} cascade;
notify pgrst, 'reload schema';
commit; select 'Y02_LIVE_CLEANUP_OK' as result;'''


def run_sql(sql, marker):
    with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
        file.write(sql)
        path = pathlib.Path(file.name)
    try:
        result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                                cwd=ROOT, text=True, capture_output=True, timeout=50)
        if result.returncode or marker not in result.stdout:
            raise RuntimeError(f'Supabase SQL step failed: {marker}')
    finally:
        path.unlink(missing_ok=True)


def run_client(user_a, token_a, user_b, token_b, workspace_a, workspace_b, base=BASE, key=KEY, fake_cursor_errors=False):
    env = os.environ.copy()
    env.pop('ASSISTER_Y02_TEST_FAKE_CURSOR_ERRORS', None)
    if fake_cursor_errors:
        env['ASSISTER_Y02_TEST_FAKE_CURSOR_ERRORS'] = '1'
    env.update({'ASSISTER_Y02_TEST_URL': base, 'ASSISTER_Y02_TEST_KEY': key,
                'ASSISTER_Y02_TEST_ACCOUNT_A': user_a, 'ASSISTER_Y02_TEST_TOKEN_A': token_a,
                'ASSISTER_Y02_TEST_ACCOUNT_B': user_b, 'ASSISTER_Y02_TEST_TOKEN_B': token_b,
                'ASSISTER_Y02_TEST_WORKSPACE_A': workspace_a, 'ASSISTER_Y02_TEST_WORKSPACE_B': workspace_b})
    if sys.platform == 'darwin':
        env['JAVA_HOME'] = subprocess.check_output(['/usr/libexec/java_home', '-v', '21'], text=True).strip()
    result = subprocess.run([str(ROOT / 'gradlew'), ':shared:data:board:desktopTest', '--tests', '*RevisionLiveIntegrationTest',
                             '--rerun-tasks', '--no-daemon', '--console=plain', '--offline'],
                            cwd=ROOT, env=env, text=True, capture_output=True, timeout=240)
    report = ROOT / 'shared/data/board/build/test-results/desktopTest/TEST-app.assister.data.board.RevisionLiveIntegrationTest.xml'
    if result.returncode or 'BUILD SUCCESSFUL' not in result.stdout or not report.exists():
        safe = (result.stdout + '\n' + result.stderr)[-3000:].replace(token_a, '[REDACTED]').replace(token_b, '[REDACTED]')
        raise RuntimeError('Live Kotlin test failed\n' + safe)
    suite = ET.parse(report).getroot()
    if int(suite.get('tests', '0')) != 1 or int(suite.get('failures', '0')) or int(suite.get('errors', '0')) or int(suite.get('skipped', '0')):
        raise RuntimeError('Live Kotlin test did not run successfully')


def main():
    user_a, token_a = login('A')
    user_b, token_b = login('B')
    if user_a == user_b:
        raise RuntimeError('Нужны два разных тестовых аккаунта')
    schema = 'y02_live_' + uuid.uuid4().hex
    workspace_a, workspace_b = str(uuid.uuid4()), str(uuid.uuid4())
    setup = build_setup(schema, user_a, user_b, workspace_a, workspace_b)
    cleanup = build_cleanup(schema)
    # The recovery SQL contains only a random schema identifier, never credentials.
    recovery = pathlib.Path(tempfile.gettempdir()) / ('assister-' + schema + '-cleanup.sql')
    descriptor = os.open(recovery, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    with os.fdopen(descriptor, 'w') as file:
        file.write(cleanup)
    attempted = False
    try:
        attempted = True
        run_sql(setup, 'Y02_LIVE_SETUP_OK')
        deadline = time.monotonic() + 30
        while True:
            status, _ = api('/rest/v1/rpc/y02_read_changes', {'p_after': 0, 'p_limit': 1}, token_a)
            if status == 200:
                break
            if status != 404 or time.monotonic() > deadline:
                raise RuntimeError(f'Live RPC is not available: HTTP {status}')
            time.sleep(1)
        status, _ = api('/rest/v1/rpc/y02_read_changes', {'p_after': 0, 'p_limit': 1})
        if status not in (401, 403, 404):
            raise RuntimeError(f'Anonymous access was not denied: HTTP {status}')
        print('Запускаю сетевую проверку Kotlin-клиента...', flush=True)
        run_client(user_a, token_a, user_b, token_b, workspace_a, workspace_b)
        print('Y02_LIVE_TWO_SESSIONS_OK', flush=True)
    finally:
        if attempted:
            try:
                run_sql(cleanup, 'Y02_LIVE_CLEANUP_OK')
                recovery.unlink(missing_ok=True)
                print('Y02_LIVE_CLEANUP_OK', flush=True)
            except Exception:
                print('Cleanup was not confirmed. Recovery SQL: ' + str(recovery), file=sys.stderr, flush=True)
                raise


def self_check():
    user_a, user_b, workspace_a, workspace_b = (str(uuid.uuid4()) for _ in range(4))
    schema = 'y02_live_' + uuid.uuid4().hex
    setup = build_setup(schema, user_a, user_b, workspace_a, workspace_b)
    setup = setup.replace('begin;\n', f"begin; insert into auth.users(id) values ('{user_a}'),('{user_b}');\n", 1)
    marker = "commit; select 'Y02_LIVE_SETUP_OK' as result;"
    if setup.count(marker) != 1:
        raise RuntimeError('Invalid setup boundary')
    setup = setup.replace(marker, '')
    checks = f'''select set_config('request.jwt.claim.sub','{user_a}',true);
do $$ begin
 if (select count(*) from public.y02_read_changes(0,200))<>3
 or has_function_privilege('anon','public.y02_read_changes(bigint,integer)','execute')
 or not has_function_privilege('authenticated','public.y02_read_changes(bigint,integer)','execute')
 then raise exception 'account A or grants invalid'; end if;
end $$;
select set_config('request.jwt.claim.sub','{user_b}',true);
do $$ begin
 if (select count(*) from public.y02_read_changes(0,200))<>1 then raise exception 'account B invalid'; end if;
end $$;
'''
    cleanup = build_cleanup(schema).replace('begin;\n', '', 1)
    end = "commit; select 'Y02_LIVE_CLEANUP_OK' as result;"
    if cleanup.count(end) != 1:
        raise RuntimeError('Invalid cleanup boundary')
    cleanup = cleanup.replace(end, f'''do $$ begin
 if to_regnamespace('{schema}') is not null or to_regprocedure('public.y02_read_changes(bigint,integer)') is not null
 then raise exception 'test objects remain'; end if;
end $$;
rollback; select 'Y02_LIVE_SETUP_CHECK_OK' as result;''')
    run_sql(setup + checks + cleanup, 'Y02_LIVE_SETUP_CHECK_OK')
    print('Y02_LIVE_SETUP_CHECK_OK')


if __name__ == '__main__':
    sys.exit('Устарело: журнал развёрнут, используйте docs/y02-live-journal-test.py')
    signal.signal(signal.SIGTERM, lambda *_: sys.exit('Interrupted'))
    if sys.argv[1:] == ['--self-check']:
        self_check()
    elif len(sys.argv) == 1:
        main()
    else:
        raise SystemExit('Usage: y02-live-session-test.py [--self-check]')

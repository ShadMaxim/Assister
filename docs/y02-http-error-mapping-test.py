#!/usr/bin/env python3
"""Check PT409/PT410 HTTP mapping using an isolated, harmless temporary RPC."""
import json
import pathlib
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
import uuid

root = pathlib.Path(__file__).resolve().parents[1]
base = 'https://kfypwcxtlcydqnyvdxvk.supabase.co'
key = 'sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo'
nonce = uuid.uuid4().hex
name = 'y02_http_probe_' + uuid.uuid4().hex
setup = f'''begin;
create function public.{name}(p_case text) returns text language plpgsql security invoker set search_path='' as $$
declare v_nonce constant text:='{nonce}';
begin
 if p_case='expired' then raise sqlstate 'PT410' using message='revision_cursor_expired'; end if;
 if p_case='ahead' then raise sqlstate 'PT409' using message='revision_cursor_ahead'; end if;
 if p_case='gap' then raise sqlstate 'PT409' using message='revision_gap'; end if;
 return v_nonce;
end $$;
revoke all on function public.{name}(text) from public,anon,authenticated;
grant execute on function public.{name}(text) to anon,authenticated;
notify pgrst,'reload schema'; commit; select 'SETUP_OK' as result;'''
cleanup = f'''begin; do $$ begin
 if exists(select 1 from pg_proc p where p.oid=to_regprocedure('public.{name}(text)')
   and position('{nonce}' in pg_get_functiondef(p.oid))>0) then execute 'drop function public.{name}(text)'; end if;
end $$; notify pgrst,'reload schema'; commit; select 'CLEANUP_OK' as result;'''


def run_sql(sql, marker):
    with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
        file.write(sql)
        path = pathlib.Path(file.name)
    try:
        result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                                cwd=root, text=True, capture_output=True, timeout=50)
        if result.returncode or marker not in result.stdout:
            raise RuntimeError(f'SQL test step failed: {marker}')
    finally:
        path.unlink(missing_ok=True)


def call(case):
    request = urllib.request.Request(base + '/rest/v1/rpc/' + name,
        data=json.dumps({'p_case': case}).encode(), headers={'apikey': key, 'Content-Type': 'application/json'}, method='POST')
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return response.status, json.loads(response.read())
    except urllib.error.HTTPError as error:
        return error.code, json.loads(error.read())


attempted = False
try:
    attempted = True
    run_sql(setup, 'SETUP_OK')
    deadline = time.monotonic() + 30
    while True:
        status, body = call('expired')
        if status != 404 or time.monotonic() > deadline:
            break
        time.sleep(1)
    if status != 410 or body.get('code') != 'PT410' or body.get('message') != 'revision_cursor_expired':
        raise RuntimeError(f'Unexpected expired-cursor response: HTTP {status}')
    for case, message in [('ahead', 'revision_cursor_ahead'), ('gap', 'revision_gap')]:
        status, body = call(case)
        if status != 409 or body.get('code') != 'PT409' or body.get('message') != message:
            raise RuntimeError(f'Unexpected {case} response: HTTP {status}')
    print('Y02_HTTP_CURSOR_ERRORS_OK', flush=True)
finally:
    if attempted:
        run_sql(cleanup, 'CLEANUP_OK')
        run_sql(f"select case when to_regprocedure('public.{name}(text)') is null then 'VERIFIED_OK' else 'LEFTOVER' end as result;", 'VERIFIED_OK')
        print('Y02_HTTP_CURSOR_ERRORS_CLEANUP_OK', flush=True)

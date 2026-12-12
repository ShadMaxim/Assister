#!/usr/bin/env python3
"""Isolated concurrency probe: temporary private schema and synthetic owner, removed in finally."""
import json, pathlib, subprocess, tempfile, time, uuid

root = pathlib.Path(__file__).resolve().parents[1]
user = str(uuid.uuid4()); workspace = str(uuid.uuid4()); operation = str(uuid.uuid4())
schema = 'y01_probe_' + uuid.uuid4().hex
card = 'probe-' + uuid.uuid4().hex
lock_key = uuid.uuid4().int % (2**62)

def run(sql, timeout=30):
    with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as f:
        f.write(sql); path = f.name
    try:
        return subprocess.run(['supabase','db','query','--remote','--yes','--file',path,'--output','json'],cwd=root,text=True,capture_output=True,timeout=timeout)
    finally:
        pathlib.Path(path).unlink(missing_ok=True)

def check(result, marker):
    if result.returncode or marker not in result.stdout:
        raise RuntimeError('Test command failed: ' + marker + '\n' + result.stderr[-1500:] + '\n' + result.stdout[-1500:])

source=(root/'docs/y02-revision-draft.sql').read_text().split('create function public.y02_read_changes')[0]
source+=(root/'docs/y01-card-text-draft.sql').read_text().split('revoke all on function assister_private.y01_set_card_text')[0]
source+=(root/'docs/y02-card-text-integration.sql').read_text()
source=source.replace('assister_private',schema)
setup=f'''begin; {source}
revoke all on schema {schema} from public, anon, authenticated;
revoke all on all functions in schema {schema} from public, anon, authenticated;
insert into auth.users(id) values ('{user}');
insert into public.workspaces(id,owner_id) values ('{workspace}','{user}');
insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values ('{workspace}','{user}','{card}','before','','a',false,0,1,1);
commit; select 'SETUP_OK' as result;'''
base=f"select set_config('request.jwt.claim.sub','{user}',true);"
call=f"{schema}.y01_set_card_text('{workspace}','{operation}','{card}','title','after')"
first=f"begin; set local statement_timeout='15s'; {base} do $$ begin if {call} <> 'accepted' then raise exception 'first failed'; end if; end $$; select pg_advisory_xact_lock({lock_key}); select pg_sleep(8); commit; select 'FIRST_OK' as result;"
second=f"begin; set local statement_timeout='15s'; {base} do $$ begin if {call} <> 'accepted' then raise exception 'retry failed'; end if; if {schema}.y01_set_card_text('{workspace}','{operation}','{card}','title','different') <> 'conflict' then raise exception 'conflict failed'; end if; end $$; commit; select 'SECOND_OK' as result;"
verify=f"select case when (select count(*) from {schema}.y01_operation_receipts where workspace_id='{workspace}' and operation_id='{operation}')=1 and (select count(*) from {schema}.y02_revision_events where owner_id='{user}' and operation_id='{operation}' and revision=1 and data->>'title'='after')=1 and (select last_revision from {schema}.y02_revision_heads where owner_id='{user}')=1 and (select title from public.cards where workspace_id='{workspace}' and id='{card}')='after' then 'VERIFY_OK' else 'VERIFY_FAILED' end as result;"
cleanup=f"begin; drop schema if exists {schema} cascade; delete from auth.users where id='{user}'; commit; select 'CLEANUP_OK' as result;"
first_process=None; temp_path=None
try:
    check(run(setup),'SETUP_OK')
    with tempfile.NamedTemporaryFile(mode='w',suffix='.sql',delete=False) as f:
        f.write(first); temp_path=f.name
    first_process=subprocess.Popen(['supabase','db','query','--remote','--yes','--file',temp_path,'--output','json'],cwd=root,text=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    deadline=time.monotonic()+15
    while True:
        ready=run(f"select case when pg_try_advisory_lock({lock_key}) then (pg_advisory_unlock({lock_key}) and false) else true end as ready;")
        if ready.returncode == 0 and json.loads(ready.stdout)['rows'][0]['ready']: break
        if first_process.poll() is not None or time.monotonic()>deadline: raise RuntimeError('First transaction did not acquire its lock')
        time.sleep(0.2)
    start=time.monotonic(); second_result=run(second); elapsed=time.monotonic()-start
    first_out,first_err=first_process.communicate(timeout=20)
    if first_process.returncode or 'FIRST_OK' not in first_out: raise RuntimeError('First transaction failed: '+first_err[-1500:])
    check(second_result,'SECOND_OK'); check(run(verify),'VERIFY_OK')
    if elapsed < 1.0: raise RuntimeError('No evidence that second transaction waited; retry test')
    print('Y02_Y01_TEXT_CONCURRENCY_OK')
finally:
    if first_process and first_process.poll() is None:
        first_process.terminate(); first_process.wait(timeout=10)
    if temp_path: pathlib.Path(temp_path).unlink(missing_ok=True)
    check(run(cleanup),'CLEANUP_OK')
    print('Y02_Y01_TEXT_CONCURRENCY_CLEANUP_OK')

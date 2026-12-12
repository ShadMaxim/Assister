#!/usr/bin/env python3
"""Delete/create concurrency probe: temporary private schema and synthetic owner, removed in finally."""
import json, pathlib, subprocess, sys, tempfile, time, uuid

root = pathlib.Path(__file__).resolve().parents[1]
user = str(uuid.uuid4()); workspace = str(uuid.uuid4()); operation = str(uuid.uuid4()); edit_operation = str(uuid.uuid4())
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

source=(root/'docs/y01-card-text-draft.sql').read_text().split('revoke all on function assister_private.y01_set_card_text')[0]
source=source.replace('assister_private',schema)
delete_source=(root/'docs/y01-column-delete-draft.sql').read_text().split('revoke all on function assister_private.y01_delete_column')[0].replace('assister_private',schema)
source += '\n' + delete_source
source += '\n' + (root/'docs/y01-card-create-draft.sql').read_text().split('revoke all on function assister_private.y01_create_card')[0].replace('assister_private',schema)
setup=f'''begin; {source}
revoke all on schema {schema} from public, anon, authenticated;
revoke all on all functions in schema {schema} from public, anon, authenticated;
insert into auth.users(id) values ('{user}');
insert into public.workspaces(id,owner_id) values ('{workspace}','{user}');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('{workspace}','{user}','project','P','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('{workspace}','{user}','source','project','S','custom','a',1,1),('{workspace}','{user}','target','project','T','later','b',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values ('{workspace}','{user}','{card}','source','before','','a',false,0,1,1);
commit; select 'SETUP_OK' as result;'''
base=f"select set_config('request.jwt.claim.sub','{user}',true);"
mode = sys.argv[1] if len(sys.argv)>1 else 'delete-first'
if mode not in ('delete-first','move-first'): raise ValueError('invalid mode')
delete=f"{schema}.y01_delete_column('{workspace}','{operation}','source','target','[{{\"id\":\"{card}\",\"sort_key\":\"z\"}}]'::jsonb)"
move=f"{schema}.y01_create_card('{workspace}','{edit_operation}','new-card','source','New','c','manual',1,null,null)"
call=delete if mode == 'delete-first' else move
first=f"begin; set local statement_timeout='15s'; {base} do $$ begin if {call} <> 'accepted' then raise exception 'first failed'; end if; end $$; select pg_advisory_xact_lock({lock_key}); select pg_sleep(8); commit; select 'FIRST_OK' as result;"
if mode == 'delete-first':
    second=f"begin; set local statement_timeout='15s'; {base} do $$ begin begin perform {move}; raise exception 'late create accepted' using errcode='22000'; exception when no_data_found then null; end; end $$; commit; select 'SECOND_OK' as result;"
    expected_count=1
    expected_state=f"exists(select 1 from public.cards where workspace_id='{workspace}' and id='{card}' and deleted_at is null and column_id='target') and not exists(select 1 from public.cards where workspace_id='{workspace}' and id='new-card') and exists(select 1 from public.board_columns where workspace_id='{workspace}' and id='source' and deleted_at is not null)"
else:
    second=f"begin; set local statement_timeout='15s'; {base} do $$ begin begin perform {delete}; raise exception 'stale delete accepted' using errcode='22000'; exception when no_data_found then null; end; end $$; commit; select 'SECOND_OK' as result;"
    expected_count=1
    expected_state=f"(select count(*) from public.cards where workspace_id='{workspace}' and id in ('{card}','new-card') and column_id='source' and deleted_at is null)=2 and exists(select 1 from public.board_columns where workspace_id='{workspace}' and id='source' and deleted_at is null)"
verify=f"select case when (select count(*) from {schema}.y01_operation_receipts where workspace_id='{workspace}' and operation_id in ('{operation}','{edit_operation}'))={expected_count} and {expected_state} then 'VERIFY_OK' else 'VERIFY_FAILED' end as result;"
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
    print('Y01_COLUMN_DELETE_CREATE_CONCURRENCY_OK')
finally:
    if first_process and first_process.poll() is None:
        first_process.terminate(); first_process.wait(timeout=10)
    if temp_path: pathlib.Path(temp_path).unlink(missing_ok=True)
    check(run(cleanup),'CLEANUP_OK')
    print('Y01_COLUMN_DELETE_CREATE_CONCURRENCY_CLEANUP_OK')

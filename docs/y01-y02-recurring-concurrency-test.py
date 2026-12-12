#!/usr/bin/env python3
"""Concurrent recurring-instance probe using isolated synthetic data, cleaned in finally."""
import json
import pathlib
import subprocess
import tempfile
import time
import uuid

root = pathlib.Path(__file__).resolve().parents[1]


def run(sql, timeout=40):
    with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
        file.write(sql)
        path = pathlib.Path(file.name)
    try:
        return subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                              cwd=root, text=True, capture_output=True, timeout=timeout)
    finally:
        path.unlink(missing_ok=True)


def check(result, marker):
    if result.returncode or marker not in result.stdout:
        raise RuntimeError(f'{marker} failed\n{result.stderr[-1800:]}\n{result.stdout[-1800:]}')


def execute(mode):
    user, workspace, operation_a, operation_b = (str(uuid.uuid4()) for _ in range(4))
    schema = 'y01_probe_' + uuid.uuid4().hex
    card_a, card_b, item_a, item_b = (str(uuid.uuid4()) for _ in range(4))
    lock_key = uuid.uuid4().int % (2**62)
    source = (root / 'docs/y02-revision-draft.sql').read_text().split('create function public.y02_read_changes')[0]
    source += (root / 'docs/y01-card-text-draft.sql').read_text().split('revoke all on function assister_private.y01_set_card_text')[0]
    source += (root / 'docs/y01-y02-recurring-instance.sql').read_text().split('revoke all on function assister_private.y01_create_recurring_instance')[0]
    source = source.replace('assister_private', schema)
    setup = f'''begin; {source}
revoke all on schema {schema} from public, anon, authenticated;
revoke all on all functions in schema {schema} from public, anon, authenticated;
insert into auth.users(id) values ('{user}');
insert into public.workspaces(id,owner_id) values ('{workspace}','{user}');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('{workspace}','{user}','project','P','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('{workspace}','{user}','column','project','C','current_week','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at,recurrence_id) values ('{workspace}','{user}','template','column','Template','','a',false,0,1,1,'template');
commit; select 'SETUP_OK' as result;'''

    def invocation(operation, card, item):
        snapshot = json.dumps({'id': card, 'column_id': 'column', 'title': 'Captured', 'description': 'Snapshot',
                               'sort_key': card, 'deadline': None, 'deadline_time': None, 'source': 'manual', 'created_at': 1})
        items = json.dumps([{'id': item, 'title': 'Checklist', 'sort_key': 'a'}])
        return f"{schema}.y01_create_recurring_instance('{workspace}','{operation}','template','2026-11-23','{snapshot}'::jsonb,'{items}'::jsonb)"

    call_a = invocation(operation_a, card_a, item_a)
    call_b = call_a if mode == 'retry' else invocation(operation_b, card_b, item_b)
    claim = f"select set_config('request.jwt.claim.sub','{user}',true);"
    first_end = 'rollback' if mode == 'rollback' else 'commit'
    expected_status = 'duplicate' if mode == 'competing' else 'accepted'
    expected_id = card_a if mode in ('competing', 'retry') else card_b
    winner_operation = operation_a if mode in ('competing', 'retry') else operation_b
    winner_item = item_a if mode in ('competing', 'retry') else item_b
    expected_receipts = 2 if mode == 'competing' else 1
    id_field = 'existing_card_id' if mode == 'competing' else 'card_id'
    first = f'''begin; set local statement_timeout='30s'; {claim}
do $$ declare result jsonb; begin result:={call_a};
if result->>'status'<>'accepted' or result->>'card_id'<>'{card_a}' then raise exception 'first operation failed'; end if; end $$;
select pg_advisory_xact_lock({lock_key}); select pg_sleep(10); {first_end}; select 'FIRST_OK' as result;'''
    second = f'''begin; set local statement_timeout='30s'; {claim}
do $$ declare result jsonb; begin result:={call_b};
if result->>'status'<>'{expected_status}' or result->>'{id_field}'<>'{expected_id}' then raise exception 'second operation failed: %',result; end if; end $$;
commit; select 'SECOND_OK' as result;'''
    verify = f'''select case when
(select count(*) from public.cards where workspace_id='{workspace}' and recurrence_id='template' and recurrence_week_start='2026-11-23')=1
and exists(select 1 from public.cards where workspace_id='{workspace}' and id='{expected_id}')
and (select count(*) from public.checklist_items where workspace_id='{workspace}' and card_id='{expected_id}' and id='{winner_item}')=1
and (select count(*) from {schema}.y01_operation_receipts where workspace_id='{workspace}')={expected_receipts}
and (select count(*) from {schema}.y02_revision_events where owner_id='{user}')=2
and (select array_agg(revision order by revision) from {schema}.y02_revision_events where owner_id='{user}' and operation_id='{winner_operation}')=array[1,2]::bigint[]
and (select last_revision from {schema}.y02_revision_heads where owner_id='{user}')=2
then 'VERIFY_OK' else 'VERIFY_FAILED' end as result;'''
    cleanup = f"begin; drop schema if exists {schema} cascade; delete from auth.users where id='{user}'; commit; select 'CLEANUP_OK' as result;"
    first_process = None
    path = None
    try:
        check(run(setup), 'SETUP_OK')
        with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
            file.write(first)
            path = pathlib.Path(file.name)
        first_process = subprocess.Popen(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                                         cwd=root, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        deadline = time.monotonic() + 25
        while True:
            ready = run(f"select case when pg_try_advisory_lock({lock_key}) then (pg_advisory_unlock({lock_key}) and false) else true end as ready;")
            if ready.returncode == 0 and json.loads(ready.stdout)['rows'][0]['ready']:
                break
            if first_process.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError('First transaction did not acquire its lock')
            time.sleep(0.2)
        start = time.monotonic()
        second_result = run(second)
        elapsed = time.monotonic() - start
        first_out, first_err = first_process.communicate(timeout=25)
        if first_process.returncode or 'FIRST_OK' not in first_out:
            raise RuntimeError('First transaction failed: ' + first_err[-1800:])
        check(second_result, 'SECOND_OK')
        if elapsed < 1.0:
            raise RuntimeError('No evidence that the second transaction waited')
        check(run(verify), 'VERIFY_OK')
        print('Y01_Y02_RECURRING_' + mode.upper() + '_OK', flush=True)
    finally:
        if first_process and first_process.poll() is None:
            first_process.terminate()
            first_process.wait(timeout=10)
        if path:
            path.unlink(missing_ok=True)
        check(run(cleanup), 'CLEANUP_OK')
        print('Y01_Y02_RECURRING_CLEANUP_OK', flush=True)


for mode in ('competing', 'retry', 'rollback'):
    execute(mode)

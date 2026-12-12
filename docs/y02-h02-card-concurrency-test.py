#!/usr/bin/env python3
"""Check workspace initialization vs card edits in both commit orders."""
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
    user, workspace, operation = (str(uuid.uuid4()) for _ in range(3))
    schema = 'y02_h02_' + uuid.uuid4().hex
    lock_key = uuid.uuid4().int % (2**62)
    source = (root / 'docs/y01-card-text-draft.sql').read_text().split('revoke all on function assister_private.y01_set_card_text')[0]
    source += (root / 'docs/y02-revision-draft.sql').read_text().split('create function public.y02_read_changes')[0]
    source += (root / 'docs/y02-card-text-integration.sql').read_text()
    source += (root / 'docs/y02-h02-workspace-integration.sql').read_text()
    source = source.replace('assister_private', schema)
    setup = f'''begin; {source}
revoke all on schema {schema} from public,anon,authenticated;
revoke all on all functions in schema {schema} from public,anon,authenticated;
insert into auth.users(id,email_confirmed_at,is_anonymous) values ('{user}',now(),false);
insert into public.workspaces(id,owner_id,time_zone) values ('{workspace}','{user}',null);
insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at)
 values ('{workspace}','{user}','card','before','','a',false,0,1,1);
commit; select 'SETUP_OK' as result;'''
    claim = f"select set_config('request.jwt.claim.sub','{user}',true);"
    workspace_call = f"(select x.time_zone from {schema}.ensure_personal_workspace('UTC') x)='UTC'"
    card_call = f"{schema}.y01_set_card_text('{workspace}','{operation}','card','title','after')='accepted'"
    first_call = workspace_call if mode == 'workspace-first' else card_call
    second_call = card_call if mode == 'workspace-first' else workspace_call
    expected = "array['workspace','card']" if mode == 'workspace-first' else "array['card','workspace']"
    first = f'''begin; set local statement_timeout='30s'; {claim}
do $$ begin if not ({first_call}) then raise exception 'first operation failed'; end if; end $$;
select pg_advisory_xact_lock({lock_key}); select pg_sleep(10); commit; select 'FIRST_OK' as result;'''
    second = f'''begin; set local statement_timeout='30s'; {claim}
do $$ begin if not ({second_call}) then raise exception 'second operation failed'; end if; end $$;
commit; select 'SECOND_OK' as result;'''
    verify = f'''select case when
exists(select 1 from public.workspaces where id='{workspace}' and owner_id='{user}' and time_zone='UTC')
and exists(select 1 from public.cards where workspace_id='{workspace}' and id='card' and title='after')
and (select last_revision from {schema}.y02_revision_heads where owner_id='{user}')=2
and (select array_agg(entity_type order by revision) from {schema}.y02_revision_events where owner_id='{user}')={expected}
and (select count(*) from {schema}.y01_operation_receipts where workspace_id='{workspace}' and operation_id='{operation}')=1
then 'VERIFY_OK' else 'VERIFY_FAILED' end as result;'''
    cleanup = f"begin; drop schema if exists {schema} cascade; delete from auth.users where id='{user}'; commit; select 'CLEANUP_OK' as result;"
    process = None
    path = None
    try:
        check(run(setup), 'SETUP_OK')
        with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
            file.write(first)
            path = pathlib.Path(file.name)
        process = subprocess.Popen(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                                   cwd=root, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        deadline = time.monotonic() + 25
        while True:
            ready = run(f"select case when pg_try_advisory_lock({lock_key}) then (pg_advisory_unlock({lock_key}) and false) else true end as ready;")
            if ready.returncode == 0 and json.loads(ready.stdout)['rows'][0]['ready']:
                break
            if process.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError('First transaction did not acquire its lock')
            time.sleep(0.2)
        start = time.monotonic()
        second_result = run(second)
        elapsed = time.monotonic() - start
        first_out, first_err = process.communicate(timeout=25)
        if process.returncode or 'FIRST_OK' not in first_out:
            raise RuntimeError('First transaction failed: ' + first_err[-1800:])
        check(second_result, 'SECOND_OK')
        if elapsed < 1:
            raise RuntimeError('No evidence that the second transaction waited')
        check(run(verify), 'VERIFY_OK')
        print('Y02_H02_CARD_' + mode.upper().replace('-', '_') + '_OK', flush=True)
    finally:
        if process and process.poll() is None:
            process.terminate()
            process.wait(timeout=10)
        if path:
            path.unlink(missing_ok=True)
        check(run(cleanup), 'CLEANUP_OK')
        print('Y02_H02_CARD_CONCURRENCY_CLEANUP_OK', flush=True)


for mode in ('workspace-first', 'card-first'):
    execute(mode)

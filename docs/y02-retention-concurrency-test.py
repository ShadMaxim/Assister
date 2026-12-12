#!/usr/bin/env python3
"""Concurrent pruning, reading and appending on isolated revision fixtures."""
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
    user, workspace, op1, op2, op3 = (str(uuid.uuid4()) for _ in range(5))
    schema = 'y02_retention_' + uuid.uuid4().hex
    lock_key = uuid.uuid4().int % (2**62)
    source = (root / 'docs/y02-revision-draft.sql').read_text().split('create function public.y02_read_changes')[0]
    source += (root / 'docs/y02-retention-draft.sql').read_text()
    source = source.replace('assister_private', schema)
    setup = f'''begin; {source}
revoke all on schema {schema} from public,anon,authenticated;
revoke all on all functions in schema {schema} from public,anon,authenticated;
insert into auth.users(id) values ('{user}');
insert into public.workspaces(id,owner_id,time_zone) values ('{workspace}','{user}','UTC');
select set_config('request.jwt.claim.sub','{user}',true);
select {schema}.y02_append_changes('{workspace}','{op1}',jsonb_build_array(
 jsonb_build_object('entity_type','card','entity_id','a','action','upsert','data',jsonb_build_object('title','A')),
 jsonb_build_object('entity_type','card','entity_id','b','action','upsert','data',jsonb_build_object('title','B'))));
select {schema}.y02_append_changes('{workspace}','{op2}',jsonb_build_array(jsonb_build_object('entity_type','card','entity_id','c','action','delete','data',null)));
commit; select 'SETUP_OK' as result;'''
    claim = f"select set_config('request.jwt.claim.sub','{user}',true);"
    end = 'rollback' if mode == 'rollback' else 'commit'
    first = f'''begin; set local statement_timeout='30s';
select set_config('assister.y02_retention_test','rollback-only',true);
do $$ begin if {schema}.y02_prune_changes_for_test('{user}',2)<>'pruned' then raise exception 'prune failed'; end if; end $$;
select pg_advisory_xact_lock({lock_key}); select pg_sleep(10); {end}; select 'FIRST_OK' as result;'''
    second = f'''begin; set local statement_timeout='30s'; {claim}
select 1 from public.workspaces where id='{workspace}' for update;
do $$ begin if {schema}.y02_append_changes('{workspace}','{op3}',jsonb_build_array(
 jsonb_build_object('entity_type','card','entity_id','d','action','upsert','data',jsonb_build_object('title','D'))))<>4
 then raise exception 'writer failed'; end if; end $$;
commit; select 'SECOND_OK' as result;'''
    read_before = f'''begin; {claim} select case when array_agg(revision order by revision)=array[1,2,3]::bigint[]
then 'READ_BEFORE_OK' else 'READ_BEFORE_FAILED' end as result from {schema}.y02_read_changes(0,20); commit;'''
    if mode == 'commit':
        check_old = f"do $$ begin begin perform {schema}.y02_read_changes(0,20); raise exception 'expired cursor accepted'; exception when sqlstate 'PT410' then null; end; end $$;"
        expected, after, floor = 'array[3,4]::bigint[]', 2, 2
    else:
        check_old = ''
        expected, after, floor = 'array[1,2,3,4]::bigint[]', 0, 0
    verify = f'''begin; {claim} {check_old}
select case when (select last_revision from {schema}.y02_revision_heads where owner_id='{user}')=4
and (select min_after_revision from {schema}.y02_revision_heads where owner_id='{user}')={floor}
and (select array_agg(revision order by revision) from {schema}.y02_read_changes({after},20))={expected}
then 'VERIFY_OK' else 'VERIFY_FAILED' end as result; commit;'''
    cleanup = f"begin; drop schema if exists {schema} cascade; delete from auth.users where id='{user}'; commit; select 'CLEANUP_OK' as result;"
    first_process = None
    second_process = None
    paths = []
    try:
        check(run(setup), 'SETUP_OK')
        for statement in (first, second):
            with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
                file.write(statement)
                paths.append(pathlib.Path(file.name))
        first_process = subprocess.Popen(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(paths[0]), '--output', 'json'],
                                         cwd=root, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        deadline = time.monotonic() + 25
        while True:
            ready = run(f"select case when pg_try_advisory_lock({lock_key}) then (pg_advisory_unlock({lock_key}) and false) else true end as ready;")
            if ready.returncode == 0 and json.loads(ready.stdout)['rows'][0]['ready']:
                break
            if first_process.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError('Pruning transaction did not acquire its lock')
            time.sleep(0.2)
        second_process = subprocess.Popen(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(paths[1]), '--output', 'json'],
                                          cwd=root, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        check(run(read_before), 'READ_BEFORE_OK')
        if first_process.poll() is not None or second_process.poll() is not None:
            raise RuntimeError('Writer and pruner were not both pending during read')
        first_out, first_err = first_process.communicate(timeout=25)
        second_out, second_err = second_process.communicate(timeout=25)
        if first_process.returncode or 'FIRST_OK' not in first_out:
            raise RuntimeError('Pruning transaction failed: ' + first_err[-1800:])
        if second_process.returncode or 'SECOND_OK' not in second_out:
            raise RuntimeError('Writer failed: ' + second_err[-1800:])
        check(run(verify), 'VERIFY_OK')
        print('Y02_RETENTION_' + mode.upper() + '_CONCURRENT_OK', flush=True)
    finally:
        for process in (first_process, second_process):
            if process and process.poll() is None:
                process.terminate()
                process.wait(timeout=10)
        for path in paths:
            path.unlink(missing_ok=True)
        check(run(cleanup), 'CLEANUP_OK')
        print('Y02_RETENTION_CONCURRENCY_CLEANUP_OK', flush=True)


for mode in ('commit', 'rollback'):
    execute(mode)

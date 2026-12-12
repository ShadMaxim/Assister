#!/usr/bin/env python3
"""Concurrent archived returns and deletion with isolated fixtures and cleanup."""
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
    user, workspace, first_op, second_op = (str(uuid.uuid4()) for _ in range(4))
    schema = 'y02_return_' + uuid.uuid4().hex
    lock_key = uuid.uuid4().int % (2**62)
    source = (root / 'docs/y01-card-text-draft.sql').read_text().split('revoke all on function assister_private.y01_set_card_text')[0]
    source += (root / 'docs/y02-revision-draft.sql').read_text().split('create function public.y02_read_changes')[0]
    source += (root / 'docs/y02-card-delete-integration.sql').read_text()
    source += (root / 'docs/y01-y02-return-archived-card.sql').read_text().split('revoke all on function assister_private.y01_return_archived_card')[0]
    source = source.replace('assister_private', schema)
    setup = f'''begin; {source}
revoke all on schema {schema} from public,anon,authenticated;
revoke all on all functions in schema {schema} from public,anon,authenticated;
insert into auth.users(id) values ('{user}');
insert into public.workspaces(id,owner_id,time_zone) values ('{workspace}','{user}','UTC');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('{workspace}','{user}','project','P','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('{workspace}','{user}','current','project','C','current_week','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,done_at,carry_count,archived_week_start,created_at,updated_at)
 values ('{workspace}','{user}','card','current','Card','','a',true,1,0,'2026-11-23',1,1);
commit; select 'SETUP_OK' as result;'''
    claim = f"select set_config('request.jwt.claim.sub','{user}',true);"
    return_first = f"{schema}.y01_return_archived_card('{workspace}','{first_op}','card','2026-11-23','current','z')"
    return_second = f"{schema}.y01_return_archived_card('{workspace}','{second_op}','card','2026-11-23','current','q')"
    delete_first = f"{schema}.y01_delete_card('{workspace}','{first_op}','card')"
    delete_second = f"{schema}.y01_delete_card('{workspace}','{second_op}','card')"
    first_call = delete_first if mode == 'delete-first' else return_first
    first = f'''begin; set local statement_timeout='30s'; {claim}
do $$ begin if {first_call}<>'accepted' then raise exception 'first failed'; end if; end $$;
select pg_advisory_xact_lock({lock_key}); select pg_sleep(10); commit; select 'FIRST_OK' as result;'''
    if mode == 'delete-first':
        second_check = f"begin perform {return_second}; raise exception 'deleted card returned'; exception when no_data_found then null; end;"
        condition = f"deleted_at is not null and archived_week_start='2026-11-23'"
        events, receipts = "array['delete']", 1
    elif mode == 'return-first':
        second_check = f"if {delete_second}<>'accepted' then raise exception 'delete failed'; end if;"
        condition = 'deleted_at is not null and archived_week_start is null'
        events, receipts = "array['upsert','delete']", 2
    else:
        second_check = f"if {return_second}<>'already_returned' then raise exception 'duplicate return accepted'; end if;"
        condition = "deleted_at is null and archived_week_start is null and sort_key='z'"
        events, receipts = "array['upsert']", 2
    second = f'''begin; set local statement_timeout='30s'; {claim}
do $$ begin {second_check} end $$; commit; select 'SECOND_OK' as result;'''
    verify = f'''select case when
exists(select 1 from public.cards where workspace_id='{workspace}' and id='card' and {condition})
and (select array_agg(action order by revision) from {schema}.y02_revision_events where owner_id='{user}')={events}
and (select count(*) from {schema}.y01_operation_receipts where workspace_id='{workspace}')={receipts}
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
        print('Y01_Y02_RETURN_' + mode.upper().replace('-', '_') + '_OK', flush=True)
    finally:
        if process and process.poll() is None:
            process.terminate()
            process.wait(timeout=10)
        if path:
            path.unlink(missing_ok=True)
        check(run(cleanup), 'CLEANUP_OK')
        print('Y01_Y02_RETURN_CONCURRENCY_CLEANUP_OK', flush=True)


for mode in ('delete-first', 'return-first', 'competing'):
    execute(mode)

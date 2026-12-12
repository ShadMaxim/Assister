#!/usr/bin/env python3
"""Y02: two writers and an intervening reader, isolated schema and synthetic owner."""
import json, pathlib, subprocess, tempfile, time, uuid
root=pathlib.Path(__file__).resolve().parents[1]
user=str(uuid.uuid4()); workspace=str(uuid.uuid4()); schema='y02_probe_'+uuid.uuid4().hex
ops=[str(uuid.uuid4()) for _ in range(3)]
lock_key=uuid.uuid4().int % (2**62)
paths=[]; processes=[]
def sqlfile(sql):
    with tempfile.NamedTemporaryFile(mode='w',suffix='.sql',delete=False) as f:
        f.write(sql); paths.append(pathlib.Path(f.name)); return f.name
def start(sql):
    process=subprocess.Popen(['supabase','db','query','--remote','--yes','--file',sqlfile(sql),'--output','json'],cwd=root,text=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    processes.append(process); return process
def finish(process, marker):
    stdout,stderr=process.communicate(timeout=35)
    if process.returncode or marker not in stdout: raise RuntimeError('Test command failed '+marker+' '+stderr[-1000:]+' '+stdout[-1000:])
    return stdout
def run(sql, marker): return finish(start(sql),marker)
source=(root/'docs/y02-revision-draft.sql').read_text().split('create function public.y02_read_changes')[0].replace('assister_private',schema)
setup=f'''begin; {source}
revoke all on schema {schema} from public,anon,authenticated;
revoke all on all functions in schema {schema} from public,anon,authenticated;
insert into auth.users(id) values ('{user}');
insert into public.workspaces(id,owner_id) values ('{workspace}','{user}');
select set_config('request.jwt.claim.sub','{user}',true);
select {schema}.y02_append_changes('{workspace}','{ops[0]}','[{{"entity_type":"card","entity_id":"initial","action":"upsert","data":{{}}}}]');
commit; select 'SETUP_OK' as result;'''
base=f"select set_config('request.jwt.claim.sub','{user}',true);"
first=f'''begin; set local statement_timeout='25s'; {base}
select {schema}.y02_append_changes('{workspace}','{ops[1]}','[{{"entity_type":"card","entity_id":"first","action":"upsert","data":{{}}}}]');
select pg_advisory_xact_lock({lock_key}); select pg_sleep(12); commit; select 'FIRST_OK' as result;'''
second=f'''begin; set local statement_timeout='25s'; {base}
select {schema}.y02_append_changes('{workspace}','{ops[2]}','[{{"entity_type":"card","entity_id":"second","action":"delete","data":null}}]');
commit; select 'SECOND_OK' as result;'''
read_before=f'''begin; {base} select case when count(*)=0 then 'READ_BEFORE_OK' else 'READ_BEFORE_FAILED' end as result from {schema}.y02_read_changes(1,10); commit;'''
verify=f'''begin; {base} select case when array_agg(revision order by revision)=array[1,2,3]::bigint[] and array_agg(entity_id order by revision)=array['initial','first','second'] and max(revision)=3 then 'VERIFY_OK' else 'VERIFY_FAILED' end as result from {schema}.y02_read_changes(0,10); commit;'''
cleanup=f"begin; drop schema if exists {schema} cascade; delete from auth.users where id='{user}'; commit; select 'CLEANUP_OK' as result;"
try:
    run(setup,'SETUP_OK')
    p1=start(first)
    deadline=time.monotonic()+15
    while True:
        out=run(f"select case when pg_try_advisory_lock({lock_key}) then (pg_advisory_unlock({lock_key}) and false) else true end as ready;",'ready')
        if json.loads(out)['rows'][0]['ready']: break
        if p1.poll() is not None or time.monotonic()>deadline: raise RuntimeError('First transaction did not acquire its lock')
        time.sleep(0.2)
    p2=start(second)
    run(read_before,'READ_BEFORE_OK')
    if p1.poll() is not None or p2.poll() is not None: raise RuntimeError('Concurrent writes were not simultaneously pending during read')
    finish(p1,'FIRST_OK'); finish(p2,'SECOND_OK')
    run(verify,'VERIFY_OK')
    print('Y02_CONCURRENT_COMMIT_ORDER_OK')
finally:
    for process in processes:
        if process.poll() is None:
            process.terminate(); process.wait(timeout=10)
    run(cleanup,'CLEANUP_OK')
    for path in paths: path.unlink(missing_ok=True)
    print('Y02_CONCURRENCY_CLEANUP_OK')

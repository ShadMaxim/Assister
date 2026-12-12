#!/usr/bin/env python3
"""Validate cursor expiration and group-safe retention in a rolled-back transaction."""
import pathlib
import subprocess
import tempfile
import uuid

root = pathlib.Path(__file__).resolve().parents[1]
a, b, wa = (str(uuid.uuid4()) for _ in range(3))
op1, op2, op3 = (str(uuid.uuid4()) for _ in range(3))
source = (root / 'docs/y02-revision-draft.sql').read_text() + (root / 'docs/y02-retention-draft.sql').read_text()
sql = f'''begin; set local statement_timeout='40s';
{source}
insert into auth.users(id) values ('{a}'),('{b}');
insert into public.workspaces(id,owner_id,time_zone) values ('{wa}','{a}','UTC');
select set_config('request.jwt.claim.sub','{a}',true);
do $$ declare x jsonb; outcome text; msg text; begin
 x:=jsonb_build_array(
  jsonb_build_object('entity_type','card','entity_id','a','action','upsert','data',jsonb_build_object('title','A')),
  jsonb_build_object('entity_type','card','entity_id','b','action','upsert','data',jsonb_build_object('title','B')));
 if assister_private.y02_append_changes('{wa}','{op1}',x)<>2 then raise exception 'first group failed'; end if;
 x:=jsonb_build_array(jsonb_build_object('entity_type','card','entity_id','c','action','delete','data',null));
 if assister_private.y02_append_changes('{wa}','{op2}',x)<>3 then raise exception 'second group failed'; end if;
 begin perform assister_private.y02_prune_changes_for_test('{a}',2); raise exception 'unsafe prune accepted';
 exception when sqlstate '0A000' then null; end;
 if has_function_privilege('authenticated','assister_private.y02_prune_changes_for_test(uuid,bigint)','execute')
 or has_function_privilege('anon','assister_private.y02_prune_changes_for_test(uuid,bigint)','execute') then raise exception 'unsafe prune grant'; end if;
 perform set_config('assister.y02_retention_test','rollback-only',true);
 begin perform assister_private.y02_prune_changes_for_test('{a}',1); raise exception 'partial group pruned';
 exception when invalid_parameter_value then null; end;
 if (select count(*) from assister_private.y02_revision_events where owner_id='{a}')<>3
 or (select min_after_revision from assister_private.y02_revision_heads where owner_id='{a}')<>0 then raise exception 'partial group changed history'; end if;
 outcome:=assister_private.y02_prune_changes_for_test('{a}',2);
 if outcome<>'pruned' or (select min_after_revision from assister_private.y02_revision_heads where owner_id='{a}')<>2
 or (select count(*) from assister_private.y02_revision_events where owner_id='{a}')<>1 then raise exception 'prune failed'; end if;
 if assister_private.y02_prune_changes_for_test('{a}',2)<>'unchanged' then raise exception 'repeat failed'; end if;
 begin perform public.y02_read_changes(0,20); raise exception 'expired cursor accepted';
 exception when sqlstate 'PT410' then get stacked diagnostics msg=message_text; if msg<>'revision_cursor_expired' then raise; end if; end;
 begin perform public.y02_read_changes(1,20); raise exception 'partial expired cursor accepted';
 exception when sqlstate 'PT410' then null; end;
 if (select array_agg(revision order by revision) from public.y02_read_changes(2,20))<>array[3]::bigint[] then raise exception 'remaining page wrong'; end if;
 if (select count(*) from public.y02_read_changes(3,20))<>0 then raise exception 'up-to-date page wrong'; end if;
 begin perform public.y02_read_changes(4,20); raise exception 'future cursor accepted';
 exception when sqlstate 'PT409' then get stacked diagnostics msg=message_text; if msg<>'revision_cursor_ahead' then raise; end if; end;
 if assister_private.y02_prune_changes_for_test('{a}',3)<>'pruned' then raise exception 'full prune failed'; end if;
 if (select count(*) from assister_private.y02_revision_events where owner_id='{a}')<>0 then raise exception 'history remains'; end if;
 begin perform public.y02_read_changes(0,20); raise exception 'empty expired history accepted';
 exception when sqlstate 'PT410' then null; end;
 x:=jsonb_build_array(jsonb_build_object('entity_type','card','entity_id','d','action','upsert','data',jsonb_build_object('title','D')));
 if assister_private.y02_append_changes('{wa}','{op3}',x)<>4 then raise exception 'head reused after prune'; end if;
 if (select array_agg(revision order by revision) from public.y02_read_changes(3,20))<>array[4]::bigint[] then raise exception 'new page wrong'; end if;
 delete from assister_private.y02_revision_events where owner_id='{a}' and revision=4;
 begin perform public.y02_read_changes(3,20); raise exception 'missing event accepted';
 exception when sqlstate 'PT409' then get stacked diagnostics msg=message_text; if msg<>'revision_gap' then raise; end if; end;
 perform set_config('request.jwt.claim.sub','{b}',true);
 if (select count(*) from public.y02_read_changes(0,20))<>0 then raise exception 'cross-account leak'; end if;
 begin perform public.y02_read_changes(1,20); raise exception 'cursor ahead of empty account accepted';
 exception when sqlstate 'PT409' then null; end;
end $$;
set local role authenticated;
select set_config('request.jwt.claim.sub','{a}',true);
do $$ begin
 begin perform public.y02_read_changes(0,20); raise exception 'authenticated expired cursor accepted';
 exception when sqlstate 'PT410' then null; end;
end $$;
reset role;
rollback;
select 'Y02_RETENTION_CURSOR_OK' as result;'''
with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
    file.write(sql)
    path = pathlib.Path(file.name)
try:
    result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                            cwd=root, text=True, capture_output=True, timeout=60)
    if result.returncode or 'Y02_RETENTION_CURSOR_OK' not in result.stdout:
        raise RuntimeError('Retention cursor test failed\n' + result.stderr[-2500:] + '\n' + result.stdout[-2500:])
    print('Y02_RETENTION_CURSOR_OK')
    print('Y02_RETENTION_ROLLED_BACK')
finally:
    path.unlink(missing_ok=True)

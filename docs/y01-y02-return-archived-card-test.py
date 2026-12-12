#!/usr/bin/env python3
"""Archived-card return, idempotency, privacy and rollback; transaction only."""
import pathlib
import subprocess
import tempfile
import uuid

root = pathlib.Path(__file__).resolve().parents[1]
a, b, wa, wb = (str(uuid.uuid4()) for _ in range(4))
ops = [str(uuid.uuid4()) for _ in range(12)]
source = (root / 'docs/y01-card-text-draft.sql').read_text()
source += (root / 'docs/y02-revision-draft.sql').read_text()
source += (root / 'docs/y01-y02-return-archived-card.sql').read_text()
sql = f'''begin; set local lock_timeout='3s'; set local statement_timeout='40s';
{source}
insert into auth.users(id) values ('{a}'),('{b}');
insert into public.workspaces(id,owner_id,time_zone) values ('{wa}','{a}','UTC'),('{wb}','{b}','UTC');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at,archived_at) values
 ('{wa}','{a}','p1','Project','a',false,1,1,null),('{wa}','{a}','p2','Other','b',false,1,1,null),
 ('{wa}','{a}','p3','Archived','c',false,1,1,5),('{wb}','{b}','pb','Foreign','a',false,1,1,null);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('{wa}','{a}','later','p1','Later','later','a',1,1),('{wa}','{a}','current','p1','Current','current_week','b',1,1),
 ('{wa}','{a}','wrong','p2','Wrong','current_week','a',1,1),('{wa}','{a}','archived-current','p3','Archived','current_week','a',1,1),
 ('{wb}','{b}','foreign-current','pb','Foreign','current_week','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,done_at,deadline,deadline_time,carry_count,archived_week_start,archived_sort_key,created_at,updated_at,deleted_at,source) values
 ('{wa}','{a}','board','later','Board','Keep description','old',true,123,'2026-12-01','11:22:33.123456789',2,'2026-11-23','archived',1,1,null,'voice'),
 ('{wa}','{a}','inbox',null,'Inbox','Keep','a',true,123,null,null,0,'2026-11-23','archived',1,1,null,'manual'),
 ('{wa}','{a}','stale','later','Stale','','a',true,123,null,null,0,'2026-11-16','archived',1,1,null,'manual'),
 ('{wa}','{a}','target','later','Target','','a',true,123,null,null,0,'2026-11-23','archived',1,1,null,'manual'),
 ('{wa}','{a}','archived-project','archived-current','Archived project','','a',true,123,null,null,0,'2026-11-23','archived',1,1,null,'manual'),
 ('{wa}','{a}','rollback','later','Rollback','','a',true,123,null,null,0,'2026-11-23','archived',1,1,null,'manual'),
 ('{wa}','{a}','deleted','later','Deleted','','a',true,123,null,null,0,'2026-11-23','archived',1,1,5,'manual'),
 ('{wb}','{b}','foreign','foreign-current','Foreign','','a',true,123,null,null,0,'2026-11-23','archived',1,1,null,'manual');
select set_config('request.jwt.claim.sub','{a}',true);
do $$ declare outcome text; begin
 outcome:=assister_private.y01_return_archived_card('{wa}','{ops[0]}','board','2026-11-23','current','z');
 if outcome<>'accepted' then raise exception 'board return failed'; end if;
 if not exists(select 1 from public.cards where workspace_id='{wa}' and id='board' and column_id='current' and sort_key='z'
   and not is_done and done_at is null and archived_week_start is null and archived_sort_key is null
   and description='Keep description' and deadline='2026-12-01' and deadline_time='11:22:33.123456789' and carry_count=2 and source='voice')
 then raise exception 'board snapshot changed unexpectedly'; end if;
 if not exists(select 1 from assister_private.y02_revision_events where owner_id='{a}' and revision=1 and operation_id='{ops[0]}'
   and entity_type='card' and entity_id='board' and action='upsert' and data->>'column_id'='current'
   and data->>'deadline_time'='11:22:33.123456789' and not (data ? 'owner_id') and not (data ? 'workspace_id'))
 then raise exception 'board revision missing'; end if;
 if assister_private.y01_return_archived_card('{wa}','{ops[0]}','board','2026-11-23','current','z')<>'accepted'
 or assister_private.y01_return_archived_card('{wa}','{ops[0]}','board','2026-11-23','current','changed')<>'conflict'
 or assister_private.y01_return_archived_card('{wa}','{ops[1]}','board','2026-11-23','current','other')<>'already_returned'
 then raise exception 'repeat or conflict failed'; end if;
 if (select last_revision from assister_private.y02_revision_heads where owner_id='{a}')<>1 then raise exception 'repeat added revision'; end if;
 outcome:=assister_private.y01_return_archived_card('{wa}','{ops[2]}','inbox','2026-11-23',null,'inbox-z');
 if outcome<>'accepted' or not exists(select 1 from public.cards where workspace_id='{wa}' and id='inbox' and column_id is null
  and archived_week_start is null and not is_done and done_at is null and sort_key='inbox-z') then raise exception 'inbox return failed'; end if;
 outcome:=assister_private.y01_return_archived_card('{wa}','{ops[3]}','stale','2026-11-23','current','z');
 if outcome<>'archive_changed' or not exists(select 1 from public.cards where workspace_id='{wa}' and id='stale' and archived_week_start='2026-11-16')
 then raise exception 'stale archive accepted'; end if;
 begin perform assister_private.y01_return_archived_card('{wa}','{ops[4]}','target','2026-11-23','wrong','z');
  raise exception 'cross-project target accepted'; exception when no_data_found then null; end;
 if exists(select 1 from assister_private.y01_operation_receipts where workspace_id='{wa}' and operation_id='{ops[4]}') then raise exception 'failed target left receipt'; end if;
 outcome:=assister_private.y01_return_archived_card('{wa}','{ops[4]}','target','2026-11-23','current','z');
 if outcome<>'accepted' then raise exception 'corrected target rejected'; end if;
 outcome:=assister_private.y01_return_archived_card('{wa}','{ops[5]}','archived-project','2026-11-23','archived-current','z');
 if outcome<>'project_archived' or not exists(select 1 from public.cards where workspace_id='{wa}' and id='archived-project' and archived_week_start='2026-11-23')
 then raise exception 'archived project accepted'; end if;
 begin perform assister_private.y01_return_archived_card('{wa}','{ops[6]}','deleted','2026-11-23','current','z');
  raise exception 'deleted card accepted'; exception when no_data_found then null; end;
 begin perform assister_private.y01_return_archived_card('{wa}','{ops[7]}','foreign','2026-11-23','current','z');
  raise exception 'foreign card accepted'; exception when no_data_found then null; end;
 begin perform assister_private.y01_return_archived_card('{wb}','{ops[7]}','foreign','2026-11-23','foreign-current','z');
  raise exception 'foreign workspace accepted'; exception when insufficient_privilege then null; end;
 begin perform assister_private.y01_return_archived_card('{wa}','{ops[8]}','stale','2026-11-24','current','z');
  raise exception 'non-Monday accepted'; exception when invalid_parameter_value then null; end;
 if (select last_revision from assister_private.y02_revision_heads where owner_id='{a}')<>3 then raise exception 'wrong revision count'; end if;
end $$;
update public.projects set archived_at=null where workspace_id='{wa}' and id='p3';
do $$ declare outcome text; begin
 outcome:=assister_private.y01_return_archived_card('{wa}','{ops[5]}','archived-project','2026-11-23','archived-current','z');
 if outcome<>'project_archived' then raise exception 'archived project outcome not stable'; end if;
 outcome:=assister_private.y01_return_archived_card('{wa}','{ops[9]}','archived-project','2026-11-23','archived-current','z');
 if outcome<>'accepted' then raise exception 'restored project return failed'; end if;
end $$;
create function pg_temp.y02_fail_return() returns trigger language plpgsql as $$
begin if new.operation_id='{ops[10]}' then raise exception 'injected' using errcode='Z0001'; end if; return new; end $$;
create trigger y02_fail_return before insert on assister_private.y02_revision_events for each row execute function pg_temp.y02_fail_return();
do $$ begin
 begin perform assister_private.y01_return_archived_card('{wa}','{ops[10]}','rollback','2026-11-23','current','z');
  raise exception 'failure unexpectedly accepted'; exception when sqlstate 'Z0001' then null; end;
 if not exists(select 1 from public.cards where workspace_id='{wa}' and id='rollback' and archived_week_start='2026-11-23' and is_done)
 or exists(select 1 from assister_private.y01_operation_receipts where workspace_id='{wa}' and operation_id='{ops[10]}')
 or (select last_revision from assister_private.y02_revision_heads where owner_id='{a}')<>4
 then raise exception 'partial return'; end if;
 if has_function_privilege('anon','public.y01_return_archived_card(uuid,uuid,text,text,text,text)','execute')
 or not has_function_privilege('authenticated','public.y01_return_archived_card(uuid,uuid,text,text,text,text)','execute')
 then raise exception 'incorrect function privileges'; end if;
end $$;
drop trigger y02_fail_return on assister_private.y02_revision_events;
set local role authenticated;
select set_config('request.jwt.claim.sub','{a}',true);
do $$ begin if public.y01_return_archived_card('{wa}','{ops[11]}','rollback','2026-11-23','current','z')<>'accepted'
then raise exception 'authenticated wrapper failed'; end if; end $$;
reset role;
rollback;
select 'Y01_Y02_RETURN_ARCHIVED_CARD_OK' as result;'''
with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
    file.write(sql)
    path = pathlib.Path(file.name)
try:
    result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                            cwd=root, text=True, capture_output=True, timeout=60)
    if result.returncode or 'Y01_Y02_RETURN_ARCHIVED_CARD_OK' not in result.stdout:
        raise RuntimeError('Archived return test failed\n' + result.stderr[-2500:] + '\n' + result.stdout[-2500:])
    print('Y01_Y02_RETURN_ARCHIVED_CARD_OK')
    print('Y01_Y02_RETURN_ARCHIVED_CARD_ROLLED_BACK')
finally:
    path.unlink(missing_ok=True)

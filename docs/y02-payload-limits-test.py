#!/usr/bin/env python3
"""Check Y02 byte limits and Y01 rollback in a single rolled-back transaction."""
import pathlib
import subprocess
import tempfile
import uuid

root = pathlib.Path(__file__).resolve().parents[1]
user, workspace, first_op, second_op, rejected_op, near_op, group_op = (str(uuid.uuid4()) for _ in range(7))
schema = 'y02_limits_' + uuid.uuid4().hex
source = (root / 'docs/y01-card-text-draft.sql').read_text().split('revoke all on function assister_private.y01_set_card_text')[0]
source += (root / 'docs/y02-revision-draft.sql').read_text().split('create function public.y02_read_changes')[0]
source += (root / 'docs/y02-column-delete-integration.sql').read_text()
source = source.replace('assister_private', schema)
sql = f'''begin;
set local statement_timeout='90s';
{source}
revoke all on schema {schema} from public, anon, authenticated;
revoke all on all functions in schema {schema} from public, anon, authenticated;
insert into auth.users(id) values ('{user}');
insert into public.workspaces(id,owner_id) values ('{workspace}','{user}');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('{workspace}','{user}','project','P','a',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('{workspace}','{user}','source','project','S','custom','a',1,1),('{workspace}','{user}','later','project','L','later','b',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at)
 values ('{workspace}','{user}','bigcard','source','Big',repeat('x',7500001),'a',false,0,1,1);
do $$
declare small jsonb; huge jsonb; near_limit jsonb; large_group jsonb; allowed_group jsonb; v_result text;
begin
 perform set_config('request.jwt.claim.sub','{user}',true);
 small:=jsonb_build_array(jsonb_build_object('entity_type','card','entity_id','small','action','upsert','data',jsonb_build_object('title','small')));
 if {schema}.y02_append_changes('{workspace}','{first_op}',small)<>1 then raise exception 'first revision'; end if;
 near_limit:=jsonb_build_array(jsonb_build_object('entity_type','card','entity_id','near','action','upsert','data',jsonb_build_object('text',repeat('x',7499000))));
 if octet_length((near_limit->0)::text)>7500000 then raise exception 'bad test boundary'; end if;
 if {schema}.y02_append_changes('{workspace}','{near_op}',near_limit)<>2 then raise exception 'allowed event rejected'; end if;
 select jsonb_agg(jsonb_build_object('entity_type','card','entity_id',n::text,'action','upsert','data',jsonb_build_object('text',repeat('x',1000000))))
 into allowed_group from generate_series(1,15) n;
 if {schema}.y02_append_changes('{workspace}','{group_op}',allowed_group)<>17 then raise exception 'allowed group rejected'; end if;
 huge:=jsonb_build_array(jsonb_build_object('entity_type','card','entity_id','large','action','upsert','data',jsonb_build_object('text',repeat('x',7500001))));
 begin
  perform {schema}.y02_append_changes('{workspace}','{rejected_op}',huge);
  raise exception 'large event unexpectedly accepted';
 exception when sqlstate '54000' then null; end;
 select jsonb_agg(jsonb_build_object('entity_type','card','entity_id',n::text,'action','upsert','data',jsonb_build_object('text',repeat('x',1000000))))
 into large_group from generate_series(1,17) n;
 begin
  perform {schema}.y02_append_changes('{workspace}','{rejected_op}',large_group);
  raise exception 'large group unexpectedly accepted';
 exception when sqlstate '54000' then null; end;
 if {schema}.y02_append_changes('{workspace}','{second_op}',small)<>18 then raise exception 'revision gap'; end if;
 begin
  v_result:={schema}.y01_delete_column('{workspace}','{rejected_op}','source','later',jsonb_build_array(jsonb_build_object('id','bigcard','sort_key','z')));
  raise exception 'oversized deletion unexpectedly accepted';
 exception when sqlstate '54000' then null; end;
 if (select last_revision from {schema}.y02_revision_heads where owner_id='{user}')<>18
 or (select count(*) from {schema}.y02_revision_events where owner_id='{user}')<>18
 or exists(select 1 from {schema}.y01_operation_receipts where workspace_id='{workspace}' and operation_id='{rejected_op}')
 or not exists(select 1 from public.cards where workspace_id='{workspace}' and id='bigcard' and column_id='source' and sort_key='a')
 or not exists(select 1 from public.board_columns where workspace_id='{workspace}' and id='source' and deleted_at is null)
 then raise exception 'partial oversized operation'; end if;
end $$;
select 'Y02_PAYLOAD_LIMITS_OK' as result;
rollback;'''
with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as file:
    file.write(sql)
    path = pathlib.Path(file.name)
try:
    result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                            cwd=root, text=True, capture_output=True, timeout=120)
    if result.returncode or 'Y02_PAYLOAD_LIMITS_OK' not in result.stdout:
        raise RuntimeError('Payload limits test failed\n' + result.stderr[-2500:] + '\n' + result.stdout[-2500:])
    print('Y02_PAYLOAD_LIMITS_OK')
    print('Y02_PAYLOAD_LIMITS_ROLLED_BACK')
finally:
    path.unlink(missing_ok=True)

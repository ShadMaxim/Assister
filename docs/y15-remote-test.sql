-- Run the whole file in one connection. Test fixtures never commit.
begin;
set local lock_timeout = '2s';
set local statement_timeout = '20s';
do $test$
declare
  a uuid := gen_random_uuid();
  b uuid := gen_random_uuid();
  wa uuid := gen_random_uuid();
  wb uuid := gen_random_uuid();
  op uuid := gen_random_uuid();
  snapshot jsonb;
  delta jsonb;
  head bigint;
begin
  insert into auth.users(id) values (a),(b);
  insert into public.workspaces(id,owner_id,created_at,time_zone)
    values (wa,a,(date_trunc('week',now() at time zone 'UTC') at time zone 'UTC') - interval '7 days','UTC'),
           (wb,b,now(),'UTC');
  insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at)
    values (wa,a,'first','A','','a',false,0,1,1),(wa,a,'second','B','','b',false,0,1,1);
  perform set_config('request.jwt.claim.sub',a::text,true);
  set local role authenticated;
  if public.y01_delete_card(wa,op,'first') is distinct from 'accepted' then raise exception 'delete'; end if;
  select max(revision) into head from public.y02_read_changes(0,200);
  if public.y01_delete_card(wa,op,'first') is distinct from 'accepted' then raise exception 'retry'; end if;
  if public.y01_delete_card(wa,op,'second') is distinct from 'conflict' then raise exception 'conflict'; end if;
  if head is null or (select max(revision) from public.y02_read_changes(0,200)) is distinct from head
     or (select count(*) from public.y02_read_changes(0,200) where operation_id=op) <> 1
     or not exists(select from public.cards where workspace_id=wa and id='second' and deleted_at is null)
  then raise exception 'revision or conflict changed data'; end if;
  select data into strict delta from public.y02_read_changes(0,200) where entity_type='closed_week';
  snapshot := public.y04_read_snapshot(wa,head,'closed_week',null,100);
  if delta is null or jsonb_array_length(snapshot->'rows') is distinct from 1
     or snapshot#>'{rows,0,data}' is distinct from delta then raise exception 'weekly projection'; end if;
  perform set_config('request.jwt.claim.sub',b::text,true);
  if exists(select from public.cards where workspace_id=wa) or exists(select from public.y02_read_changes(0,200))
  then raise exception 'foreign rows'; end if;
  begin
    perform public.y04_read_snapshot(wa,null,'workspace',null,100);
    raise exception 'foreign snapshot';
  exception when insufficient_privilege then null;
  end;
  begin
    perform public.y01_delete_card(wa,gen_random_uuid(),'second');
    raise exception 'foreign write';
  exception when insufficient_privilege then null;
  end;
end $test$;
rollback;
select 'Y15_OK' as result;

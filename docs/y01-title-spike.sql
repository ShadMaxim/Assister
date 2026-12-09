begin;
-- Test-only spike: all changes are rolled back; not a production migration.
create temporary table y01_receipts (
 owner_id uuid not null, workspace_id uuid not null, operation_id uuid not null,
 payload jsonb not null, primary key(workspace_id, operation_id)
) on commit drop;
insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at)
values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','y01-test-card','before','','a',false,0,0,0);
create function pg_temp.y01_accept_title(p_workspace uuid,p_operation uuid,p_card text,p_title text,p_inject_failure boolean default false)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb;
begin
 if v_uid is null or not exists(select 1 from public.workspaces where id=p_workspace and owner_id=v_uid) then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_title is null or length(p_title)=0 then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('card',p_card,'title',p_title);
 insert into pg_temp.y01_receipts(owner_id,workspace_id,operation_id,payload) values(v_uid,p_workspace,p_operation,v_request)
 on conflict (workspace_id,operation_id) do nothing;
 if not found then
  select payload into strict v_prior from pg_temp.y01_receipts where workspace_id=p_workspace and operation_id=p_operation;
  if v_prior <> v_request then return 'conflict'; end if;
  return 'accepted';
 end if;
 update public.cards set title=p_title where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null;
 if not found then raise exception 'unavailable' using errcode='P0002'; end if;
 if p_inject_failure then raise exception 'injected' using errcode='P0001'; end if;
 return 'accepted';
end;
$$;
revoke all on function pg_temp.y01_accept_title(uuid,uuid,text,text,boolean) from public;
grant execute on function pg_temp.y01_accept_title(uuid,uuid,text,text,boolean) to authenticated;
set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; begin
 outcome:=pg_temp.y01_accept_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','after',false);
 if outcome <> 'accepted' then raise exception 'first operation failed'; end if;
 outcome:=pg_temp.y01_accept_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','after',false);
 if outcome <> 'accepted' then raise exception 'repeat failed'; end if;
 outcome:=pg_temp.y01_accept_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','different',false);
 if outcome <> 'conflict' then raise exception 'payload mismatch accepted'; end if;
 begin
  perform pg_temp.y01_accept_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','y01-test-card','must-rollback',true);
  raise exception 'injection not triggered' using errcode='22000';
 exception when raise_exception then null; end;
 if (select title from public.cards where id='y01-test-card' and workspace_id='61000000-0000-4000-8000-000000000001') <> 'after' then raise exception 'partial mutation'; end if;
end $$;
select set_config('request.jwt.claim.sub','52000000-0000-4000-8000-000000000002',true);
do $$ begin
 begin
  perform pg_temp.y01_accept_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','y01-test-card','stolen',false);
  raise exception 'foreign workspace accepted' using errcode='22000';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
do $$ begin
 if (select count(*) from pg_temp.y01_receipts where operation_id='71000000-0000-4000-8000-000000000002') <> 0 then raise exception 'failed operation persisted'; end if;
end $$;
rollback;
select 'Y01_TITLE_SPIKE_OK' as result;

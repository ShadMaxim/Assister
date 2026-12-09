begin;
-- Y01 draft, NOT A MIGRATION. Only card title; direct-write bypass remains open.
-- Do not deploy: broader protocol, permissions and concurrency tests are incomplete.
create schema if not exists assister_private;
create table assister_private.y01_operation_receipts (
 workspace_id uuid not null references public.workspaces(id) on delete cascade,
 operation_id uuid not null,
 owner_id uuid not null,
 request jsonb not null,
 outcome text not null,
 primary key(workspace_id, operation_id)
);
alter table assister_private.y01_operation_receipts enable row level security;
revoke all on assister_private.y01_operation_receipts from public, anon, authenticated;

create function assister_private.y01_set_card_title(p_workspace uuid,p_operation uuid,p_card text,p_title text)
returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid();
 v_request jsonb;
 v_prior jsonb;
 v_outcome text;
begin
 if v_uid is null or not exists(select 1 from public.workspaces where id=p_workspace and owner_id=v_uid) then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or p_title is null or length(trim(p_title))=0 or length(p_title)>10000 then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','set','field','title','value',p_title);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 update public.cards set title=p_title, updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where workspace_id=p_workspace and owner_id=v_uid and id=p_card and deleted_at is null;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_set_card_title(uuid,uuid,text,text) from public, anon, authenticated;
grant usage on schema assister_private to authenticated;
grant execute on function assister_private.y01_set_card_title(uuid,uuid,text,text) to authenticated;
create function public.y01_set_card_title(p_workspace uuid,p_operation uuid,p_card text,p_title text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_set_card_title(p_workspace,p_operation,p_card,p_title);
$$;
revoke all on function public.y01_set_card_title(uuid,uuid,text,text) from public, anon, authenticated;
grant execute on function public.y01_set_card_title(uuid,uuid,text,text) to authenticated;

insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),
 ('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.cards(workspace_id,owner_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at)
values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','y01-test-card','before','','a',false,0,0,0);

set local role authenticated;
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
do $$ declare outcome text; begin
 outcome:=public.y01_set_card_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','after');
 if outcome <> 'accepted' then raise exception 'first operation failed'; end if;
 outcome:=public.y01_set_card_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','after');
 if outcome <> 'accepted' then raise exception 'retry failed'; end if;
 outcome:=public.y01_set_card_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000001','y01-test-card','different');
 if outcome <> 'conflict' then raise exception 'mismatch accepted'; end if;
 begin
  perform public.y01_set_card_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000002','missing-card','title');
  raise exception 'missing object accepted' using errcode='22000';
 exception when no_data_found then null; end;
 if (select title from public.cards where id='y01-test-card' and workspace_id='61000000-0000-4000-8000-000000000001') <> 'after' then raise exception 'wrong title'; end if;
end $$;
select set_config('request.jwt.claim.sub','52000000-0000-4000-8000-000000000002',true);
do $$ begin
 begin
  perform public.y01_set_card_title('61000000-0000-4000-8000-000000000001','71000000-0000-4000-8000-000000000003','y01-test-card','stolen');
  raise exception 'foreign workspace accepted' using errcode='22000';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
do $$ begin
 if (select count(*) from assister_private.y01_operation_receipts where operation_id='71000000-0000-4000-8000-000000000002') <> 0 then raise exception 'failed operation persisted'; end if;
end $$;
rollback;
select 'Y01_DRAFT_TRANSACTION_OK' as result;

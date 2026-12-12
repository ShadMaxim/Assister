begin;
set local lock_timeout='2s';
set local statement_timeout='60s';
-- Checks of the Y01 migration itself: restoring a deleted card, the account time zone
-- and the closed direct-write bypass. Runs through y01-migration-suite.py, which puts the
-- migration text before this fixture; everything rolls back.
insert into auth.users(id) values ('51000000-0000-4000-8000-000000000001'),('52000000-0000-4000-8000-000000000002');
insert into public.workspaces(id,owner_id) values ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001'),('62000000-0000-4000-8000-000000000002','52000000-0000-4000-8000-000000000002');
insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project-a','A','a',false,1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','project-b','B','b',false,1,1);
insert into public.board_columns(workspace_id,owner_id,id,project_id,title,kind,sort_key,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','column-a','project-a','Current','current_week','a',1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','column-b','project-b','Current','current_week','a',1,1);
insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card-a','column-a','A','','a',false,0,1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card-b','column-b','B','','a',false,0,1,1),
 ('61000000-0000-4000-8000-000000000001','51000000-0000-4000-8000-000000000001','card-inbox',null,'Inbox','','a',false,0,1,1);
select set_config('request.jwt.claim.sub','51000000-0000-4000-8000-000000000001',true);
set local role authenticated;
do $$
declare ws uuid:='61000000-0000-4000-8000-000000000001'; outcome text; head bigint;
begin
 -- Restore after delete; repeat and conflict of the same UUID.
 if public.y01_delete_card(ws,'73000000-0000-4000-8000-000000000001','card-a')<>'accepted' then raise exception 'delete a'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000002','card-a','73000000-0000-4000-8000-000000000001')<>'accepted' then raise exception 'restore a'; end if;
 if not exists(select 1 from public.cards where id='card-a' and deleted_at is null) then raise exception 'card a not restored'; end if;
 if not exists(select 1 from public.y02_read_changes(1,1) where operation_id='73000000-0000-4000-8000-000000000002' and action='upsert' and entity_id='card-a' and data->'deleted_at'='null'::jsonb) then raise exception 'restore revision'; end if;
 select max(revision) into head from public.y02_read_changes(0,200);
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000002','card-a','73000000-0000-4000-8000-000000000001')<>'accepted' then raise exception 'restore retry'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000002','card-a','73000000-0000-4000-8000-000000000009')<>'conflict' then raise exception 'restore payload conflict'; end if;
 if (select max(revision) from public.y02_read_changes(0,200))<>head then raise exception 'retry added revision'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000003','card-a','73000000-0000-4000-8000-000000000001')<>'already_restored' then raise exception 'already restored'; end if;
 -- A later deletion makes the older undo stale.
 if public.y01_delete_card(ws,'73000000-0000-4000-8000-000000000004','card-a')<>'accepted' then raise exception 'delete a again'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000005','card-a','73000000-0000-4000-8000-000000000001')<>'conflict' then raise exception 'stale undo accepted'; end if;
 if not exists(select 1 from public.cards where id='card-a' and deleted_at is not null) then raise exception 'stale undo restored'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000006','card-a','73000000-0000-4000-8000-000000000004')<>'accepted' then raise exception 'restore latest delete'; end if;
 -- Destination no longer active: the stored outcome is unavailable and the card stays deleted.
 if public.y01_delete_card(ws,'73000000-0000-4000-8000-000000000007','card-b')<>'accepted' then raise exception 'delete b'; end if;
 if public.y01_set_project_archive(ws,'73000000-0000-4000-8000-000000000008','project-b',123)<>'accepted' then raise exception 'archive b'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000010','card-b','73000000-0000-4000-8000-000000000007')<>'unavailable' then raise exception 'archived destination'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000010','card-b','73000000-0000-4000-8000-000000000007')<>'unavailable' then raise exception 'unavailable retry'; end if;
 if not exists(select 1 from public.cards where id='card-b' and deleted_at is not null) then raise exception 'archived card restored'; end if;
 -- Inbox card has no column.
 if public.y01_delete_card(ws,'73000000-0000-4000-8000-000000000011','card-inbox')<>'accepted' then raise exception 'delete inbox'; end if;
 if public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000012','card-inbox','73000000-0000-4000-8000-000000000011')<>'accepted' then raise exception 'restore inbox'; end if;
 -- Missing card and invalid request leave no receipt.
 begin perform public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000013','missing','73000000-0000-4000-8000-000000000011'); raise exception 'missing accepted' using errcode='22000'; exception when no_data_found then null; end;
 begin perform public.y01_restore_deleted_card(ws,'73000000-0000-4000-8000-000000000014','card-a','73000000-0000-4000-8000-000000000014'); raise exception 'self undo accepted' using errcode='22000'; exception when invalid_parameter_value then null; end;

 -- Account time zone.
 if public.y01_set_account_time_zone(ws,'74000000-0000-4000-8000-000000000001','Europe/Moscow',null,null)<>'accepted' then raise exception 'zone'; end if;
 if not exists(select 1 from public.workspaces where id=ws and time_zone='Europe/Moscow' and pending_time_zone is null) then raise exception 'zone stored'; end if;
 select max(revision) into head from public.y02_read_changes(0,200);
 if not exists(select 1 from public.y02_read_changes(head-1,1) where entity_type='workspace' and entity_id=ws::text and data->>'time_zone'='Europe/Moscow' and not (data ? 'owner_id')) then raise exception 'zone revision'; end if;
 if public.y01_set_account_time_zone(ws,'74000000-0000-4000-8000-000000000001','Europe/Moscow',null,null)<>'accepted' then raise exception 'zone retry'; end if;
 if public.y01_set_account_time_zone(ws,'74000000-0000-4000-8000-000000000001','Asia/Tokyo',null,null)<>'conflict' then raise exception 'zone conflict'; end if;
 if public.y01_set_account_time_zone(ws,'74000000-0000-4000-8000-000000000002','Europe/Moscow','Asia/Tokyo',1767225600000)<>'accepted' then raise exception 'pending zone'; end if;
 if not exists(select 1 from public.workspaces where id=ws and pending_time_zone='Asia/Tokyo' and pending_time_zone_from=1767225600000) then raise exception 'pending stored'; end if;
 select max(revision) into head from public.y02_read_changes(0,200);
 if public.y01_set_account_time_zone(ws,'74000000-0000-4000-8000-000000000003','Europe/Moscow','Asia/Tokyo',1767225600000)<>'accepted' then raise exception 'same zone'; end if;
 if (select max(revision) from public.y02_read_changes(0,200))<>head then raise exception 'unchanged zone added revision'; end if;
 begin perform public.y01_set_account_time_zone(ws,'74000000-0000-4000-8000-000000000004','Mars/Base',null,null); raise exception 'bad zone accepted' using errcode='22000'; exception when invalid_parameter_value then null; end;
 begin perform public.y01_set_account_time_zone(ws,'74000000-0000-4000-8000-000000000005','Europe/Moscow','Asia/Tokyo',null); raise exception 'half pending accepted' using errcode='22000'; exception when invalid_parameter_value then null; end;

 -- Direct writes are closed; owner reads still work.
 begin insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values (ws,'51000000-0000-4000-8000-000000000001','direct','D','z',false,1,1); raise exception 'direct insert' using errcode='22000'; exception when insufficient_privilege then null; end;
 begin update public.cards set title='Direct' where id='card-a'; raise exception 'direct update' using errcode='22000'; exception when insufficient_privilege then null; end;
 begin delete from public.cards where id='card-a'; raise exception 'direct delete' using errcode='22000'; exception when insufficient_privilege then null; end;
 begin update public.workspaces set time_zone='UTC' where id=ws; raise exception 'direct workspace update' using errcode='22000'; exception when insufficient_privilege then null; end;
 begin insert into public.closed_weeks(workspace_id) values (ws); raise exception 'direct closed week' using errcode='22000'; exception when insufficient_privilege then null; end;
 if (select count(*) from public.cards)<>3 then raise exception 'owner select'; end if;
end $$;
select set_config('request.jwt.claim.sub','52000000-0000-4000-8000-000000000002',true);
do $$ begin
 begin perform public.y01_restore_deleted_card('61000000-0000-4000-8000-000000000001','75000000-0000-4000-8000-000000000001','card-b','73000000-0000-4000-8000-000000000007'); raise exception 'foreign restore' using errcode='22000'; exception when insufficient_privilege then null; end;
 begin perform public.y01_set_account_time_zone('61000000-0000-4000-8000-000000000001','75000000-0000-4000-8000-000000000002','UTC',null,null); raise exception 'foreign zone' using errcode='22000'; exception when insufficient_privilege then null; end;
 if exists(select 1 from public.cards) then raise exception 'foreign cards visible'; end if;
end $$;
reset role;
do $$
declare f regprocedure; t text;
begin
 if exists(select 1 from assister_private.y01_operation_receipts where operation_id in
   ('73000000-0000-4000-8000-000000000013','73000000-0000-4000-8000-000000000014','74000000-0000-4000-8000-000000000004',
    '74000000-0000-4000-8000-000000000005','75000000-0000-4000-8000-000000000001','75000000-0000-4000-8000-000000000002'))
 then raise exception 'failed receipt survived'; end if;
 for f in select p.oid::regprocedure from pg_catalog.pg_proc p join pg_catalog.pg_namespace n on n.oid=p.pronamespace
   where (n.nspname='public' and (p.proname like 'y01\_%' or p.proname like 'y02\_%')) or n.nspname='assister_private' loop
  if has_function_privilege('anon',f,'execute') then raise exception 'anon can execute %',f; end if;
 end loop;
 foreach t in array array['workspaces','projects','board_columns','cards','checklist_items','labels','card_labels',
   'card_links','card_comments','closed_weeks','closed_week_projects','week_summary_cards'] loop
  if has_table_privilege('authenticated',format('public.%I',t),'INSERT,UPDATE,DELETE,TRUNCATE')
   or has_any_column_privilege('authenticated',format('public.%I',t),'INSERT,UPDATE')
   or not has_table_privilege('authenticated',format('public.%I',t),'SELECT')
  then raise exception 'privileges of %',t; end if;
 end loop;
 if not has_function_privilege('authenticated','public.y01_restore_deleted_card(uuid,uuid,text,uuid)','execute')
  or not has_function_privilege('authenticated','public.y01_set_account_time_zone(uuid,uuid,text,text,bigint)','execute')
  or not has_function_privilege('authenticated','public.ensure_personal_workspace(text)','execute')
 then raise exception 'client rpc privileges'; end if;
end $$;
rollback;
select 'Y01_MIGRATION_OK' as result;

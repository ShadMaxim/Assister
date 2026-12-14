-- Execute as one transaction. All accounts, receipts, events and fixtures are rolled back.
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
    snapshot jsonb := '{
        "projects":[{"id":"home","name":"Дом","sort_key":"a","is_pinned":false,"color":"green","created_at":1,"updated_at":2}],
        "board_columns":[],"cards":[],"checklist_items":[],"labels":[],
        "card_labels":[],"card_links":[],"card_comments":[],
        "closed_weeks":[{"week_start":"2024-01-01","closed_at":2,"archived_count":0,"carried_count":0,
            "raised_count":0,"inbox_archived":0,"most_carried":"[]"}],
        "closed_week_projects":[],"week_summary_cards":[]
    }';
    changed jsonb;
    head bigint;
begin
    insert into auth.users(id) values (a),(b);
    insert into public.workspaces(id,owner_id,time_zone) values (wa,a,'UTC'),(wb,b,'UTC');
    perform set_config('request.jwt.claim.sub',a::text,true);
    set local role authenticated;
    if public.h07_import_profile(wa,op,snapshot) is distinct from 'accepted' then raise exception 'first import'; end if;
    select max(revision) into head from public.y02_read_changes(0,200);
    if head is distinct from 2 or public.h07_import_profile(wa,op,snapshot) is distinct from 'accepted'
        then raise exception 'lost response head %',head; end if;
    changed := jsonb_set(snapshot,'{projects,0,id}','"second"');
    if public.h07_import_profile(wa,op,changed) is distinct from 'conflict' then raise exception 'UUID'; end if;
    if public.h07_import_profile(wa,gen_random_uuid(),changed) is distinct from 'conflict'
        then raise exception 'archive conflict'; end if;
    if exists(select from public.projects where workspace_id=wa and id='second')
        then raise exception 'partial import'; end if;
    if public.h07_import_profile(wa,gen_random_uuid(),jsonb_set(snapshot,'{closed_weeks}','[]')) is distinct from 'conflict'
        then raise exception 'project conflict'; end if;
    if (select max(revision) from public.y02_read_changes(0,200)) is distinct from head
        then raise exception 'duplicate events'; end if;
    if public.h07_import_profile(wa,gen_random_uuid(),jsonb_set(changed,'{closed_weeks}','[]')) is distinct from 'accepted'
        then raise exception 'second import'; end if;
    if (select count(*) from public.projects where workspace_id=wa)<>2
        then raise exception 'nonempty destination'; end if;
    changed := jsonb_set(changed,'{projects}','[]');
    changed := jsonb_set(changed,'{closed_weeks}','[]');
    changed := jsonb_set(changed,'{cards}','[{"id":"tea","column_id":null,"title":"Чай","description":"",
        "sort_key":"a","is_done":false,"carry_count":0,"created_at":1,"updated_at":2,"source":"manual"}]');
    changed := jsonb_set(changed,'{checklist_items}','[{"id":"item","card_id":"tea","title":"Вода","is_done":true,
        "sort_key":"a","created_at":1,"updated_at":2}]');
    begin
        perform public.h07_import_profile(wa,gen_random_uuid(),jsonb_set(changed,'{checklist_items,0,card_id}','"absent"'));
        raise exception 'orphan accepted';
    exception when invalid_parameter_value then null;
    end;
    if public.h07_import_profile(wa,gen_random_uuid(),changed) is distinct from 'accepted' then
        raise exception 'nested records';
    end if;
    if not exists(select from public.checklist_items where workspace_id=wa and card_id='tea' and is_done)
        then raise exception 'missing checklist'; end if;
    perform set_config('request.jwt.claim.sub',b::text,true);
    begin
        perform public.h07_import_profile(wa,op,snapshot);
        raise exception 'foreign import';
    exception when insufficient_privilege then null;
    end;
    if exists(select from public.projects where workspace_id=wa)
        or has_function_privilege('anon','public.h07_import_profile(uuid,uuid,jsonb)','execute')
        then raise exception 'profile isolation'; end if;
end $test$;
rollback;
select 'H07_IMPORT_OK' as result;

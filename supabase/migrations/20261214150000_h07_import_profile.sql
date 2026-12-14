-- Imported history may predate the workspace. Do not invent intervening weeks.
create or replace function assister_private.y11_catch_up(at_time timestamptz)
returns void language plpgsql set search_path = '' as $$
declare
 w public.workspaces;
 monday date;
 transition_day date;
 boundary timestamptz;
begin
 select * into w from public.workspaces where owner_id=auth.uid() for update;
 if not found or w.time_zone is null then return; end if;
 select greatest(max(week_start)::date+7,date_trunc('week',w.created_at at time zone w.time_zone)::date)
 into monday from public.closed_weeks where workspace_id=w.id;
 transition_day:=(to_timestamp(w.pending_time_zone_from/1000.0) at time zone w.time_zone)::date;
 loop
  boundary:=(monday+7)::timestamp at time zone
    (case when monday>=transition_day then w.pending_time_zone else w.time_zone end);
  exit when boundary>at_time;
  perform assister_private.y11_close(w,monday,(extract(epoch from boundary)*1000)::bigint);
  monday:=monday+7;
 end loop;
end $$;

-- A single v1 operation. The workspace lock serializes imports with writes and week closing.
create function assister_private.h07_import_profile(p_workspace uuid, p_operation uuid, p_snapshot jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := auth.uid();
    zone text;
    request_key jsonb;
    previous jsonb;
    outcome_text text;
    scope_fields jsonb;
    part record;
    batch jsonb;
    events jsonb := '[]'::jsonb;
    tables constant text[] := array['projects','board_columns','cards','checklist_items','labels',
        'card_labels','card_links','card_comments','closed_weeks','closed_week_projects','week_summary_cards'];
begin
    select w.time_zone into zone from public.workspaces w
        where w.id = p_workspace and w.owner_id = uid for update;
    if not found or uid is null then raise exception 'forbidden' using errcode='42501'; end if;
    if p_operation is null or jsonb_typeof(p_snapshot) is distinct from 'object'
       or p_snapshot - tables <> '{}'::jsonb
       or exists (select from unnest(tables) t where jsonb_typeof(p_snapshot->t) is distinct from 'array')
    then raise exception 'invalid import' using errcode='22023'; end if;
    if octet_length(p_snapshot::text) > 16000000 then
        raise exception 'snapshot too large' using errcode='54000';
    end if;
    -- The receipt stores a digest, not a second copy of the user's board.
    request_key := jsonb_build_object('action','h07_import_profile',
        'sha256',encode(sha256(convert_to(p_snapshot::text,'UTF8')),'hex'));
    select request,outcome into previous,outcome_text from assister_private.y01_operation_receipts
        where workspace_id=p_workspace and operation_id=p_operation and owner_id=uid;
    if found then
        return case when previous=request_key then outcome_text else 'conflict' end;
    end if;

    -- Children may only refer to the imported graph. Historical summaries can reference
    -- since-deleted projects/cards but may never extend an existing week.
    for part in select * from (values
            ('board_columns','project_id','projects','id'),('cards','column_id','board_columns','id'),
            ('checklist_items','card_id','cards','id'),('card_comments','card_id','cards','id'),
            ('card_links','card_id','cards','id'),('card_labels','card_id','cards','id'),
            ('card_labels','label_id','labels','id'),
            ('closed_week_projects','week_start','closed_weeks','week_start'),
            ('week_summary_cards','week_start','closed_weeks','week_start')
        ) refs(child,fk,parent,pk)
    loop
        if exists (
            select from jsonb_array_elements(p_snapshot->part.child) c
            where c->>part.fk is not null and not exists (
                select from jsonb_array_elements(p_snapshot->part.parent) r where r->>part.pk=c->>part.fk
            )
        ) then raise exception 'missing parent' using errcode='22023'; end if;
    end loop;
    if exists (
        select from jsonb_array_elements(p_snapshot->'board_columns') c
        where c->>'kind' not in ('current_week','next_week','later','custom')
    ) or exists (
        select from jsonb_each(p_snapshot) groupset, lateral jsonb_array_elements(groupset.value) item,
            lateral jsonb_each_text(item) field
        where (field.key='id' and btrim(field.value)='')
           or (case when field.key in ('carry_count','archived_count','carried_count','raised_count',
                'inbox_archived','archived','carried','raised','position')
                   then field.value::bigint not between 0 and 2147483647 else false end)
    ) or exists (
        select from jsonb_array_elements(p_snapshot->'closed_weeks') w
        where w->>'week_start' !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$'
            or extract(isodow from (w->>'week_start')::date) <> 1
            or (w->>'week_start')::date >= date_trunc('week',statement_timestamp() at time zone coalesce(zone,'UTC'))::date
            or jsonb_typeof((w->>'most_carried')::jsonb) is distinct from 'array'
    ) then raise exception 'invalid references or week' using errcode='22023'; end if;

    scope_fields := jsonb_build_object('owner_id',uid,'workspace_id',p_workspace);
    begin
        perform assister_private.y11_catch_up(statement_timestamp());
        -- Only constant identifiers reach format(). Publish the rows read back from PostgreSQL.
        for part in select * from (values
            ('projects','project'),('board_columns','column'),('cards','card'),
            ('checklist_items','checklist_item'),('labels','label'),('card_labels','card_label'),
            ('card_links','card_link'),('card_comments','comment')
        ) as kinds(tbl,kind) loop
            if exists(select from jsonb_array_elements(p_snapshot->part.tbl) x
                where jsonb_typeof(x) <> 'object' or x->>'deleted_at' is not null)
            then raise exception 'invalid live record' using errcode='22023'; end if;
            execute format($insert$
                with added as (
                    insert into public.%1$I
                    select row_data.* from jsonb_array_elements($1) x
                    cross join lateral jsonb_populate_record(null::public.%1$I,x || $2) row_data
                    returning *
                )
                select coalesce(jsonb_agg(jsonb_build_object('entity_type',$3,'entity_id',a.id,
                    'action','upsert','data',to_jsonb(a)-'workspace_id'-'owner_id') order by a.id),'[]'::jsonb)
                from added a
            $insert$,part.tbl) into batch using p_snapshot->part.tbl,scope_fields,part.kind;
            events := events || batch;
        end loop;

        for part in select unnest(array['closed_weeks','closed_week_projects','week_summary_cards']) as tbl loop
            execute format($insert$
                insert into public.%1$I
                select row_data.* from jsonb_array_elements($1) x
                cross join lateral jsonb_populate_record(null::public.%1$I,x || $2) row_data
            $insert$,part.tbl) using p_snapshot->part.tbl,scope_fields;
        end loop;
        select coalesce(jsonb_agg(jsonb_build_object('entity_type','closed_week','entity_id',v.id,
            'action','upsert','data',v.data) order by v.id),'[]'::jsonb) into batch
        from assister_private.y12_weeks v where v.workspace_id=p_workspace and v.owner_id=uid
            and v.id in (select w->>'week_start' from jsonb_array_elements(p_snapshot->'closed_weeks') w);
        events := events || batch;
        if jsonb_array_length(events)>10001 then raise exception 'too many rows' using errcode='54000'; end if;
        perform assister_private.y02_append_changes(p_workspace,p_operation,events);
        outcome_text := 'accepted';
    exception
        when unique_violation then outcome_text := 'conflict';
        when not_null_violation or check_violation then raise exception 'invalid import row' using errcode='22023';
    end;
    insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
        values(p_workspace,p_operation,uid,request_key,outcome_text);
    return outcome_text;
end $$;

revoke all on function assister_private.h07_import_profile(uuid,uuid,jsonb) from public,anon,authenticated;
grant execute on function assister_private.h07_import_profile(uuid,uuid,jsonb) to authenticated;

create function public.h07_import_profile(p_workspace uuid,p_operation uuid,p_snapshot jsonb)
returns text language sql security invoker set search_path = '' as $$
    select assister_private.h07_import_profile(p_workspace,p_operation,p_snapshot);
$$;
revoke all on function public.h07_import_profile(uuid,uuid,jsonb) from public,anon,authenticated;
grant execute on function public.h07_import_profile(uuid,uuid,jsonb) to authenticated;

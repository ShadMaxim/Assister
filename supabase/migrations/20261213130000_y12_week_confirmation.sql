-- A period is one immutable projection, shared by delta downloads and snapshots.
create view assister_private.y12_weeks as
select w.owner_id,w.workspace_id,w.week_start as id,
 (to_jsonb(w)-'workspace_id'-'owner_id') || jsonb_build_object(
   'id',w.week_start,
   'projects',coalesce((select jsonb_agg(to_jsonb(p)-'workspace_id'-'owner_id' order by project_id)
     from public.closed_week_projects p where (p.workspace_id,p.owner_id,p.week_start) =
     (w.workspace_id,w.owner_id,w.week_start)),'[]'::jsonb),
   'cards',coalesce((select jsonb_agg(to_jsonb(c)-'workspace_id'-'owner_id' order by position)
     from public.week_summary_cards c where (c.workspace_id,c.owner_id,c.week_start) =
     (w.workspace_id,w.owner_id,w.week_start)),'[]'::jsonb)) as data
from public.closed_weeks w;
revoke all on assister_private.y12_weeks from public,anon,authenticated;

-- Capture the accepted period at write time. Re-reading history later must not
-- reinterpret a completion in the current time zone or the week of the download.
alter table assister_private.y08_history add column accepted_week date;
create or replace function assister_private.y08_record() returns trigger
language plpgsql set search_path = '' as $$
declare monday date;
begin
 if new.entity_type='card' and new.data->>'is_done'='true' and exists (
   select 1 from assister_private.y01_operation_receipts r
   where (r.owner_id,r.workspace_id,r.operation_id)=(new.owner_id,new.workspace_id,new.operation_id)
   and r.request->>'action'='set_status'
 ) then
  select greatest(date_trunc('week',statement_timestamp() at time zone
    (case when w.pending_time_zone_from <= extract(epoch from statement_timestamp())*1000
          then w.pending_time_zone else w.time_zone end))::date,
    (select max(week_start)::date+7 from public.closed_weeks where workspace_id=w.id))
  into monday from public.workspaces w where w.id=new.workspace_id and w.owner_id=new.owner_id;
 end if;
 insert into assister_private.y08_history values
 (new.owner_id,new.workspace_id,new.revision,new.operation_id,new.entity_type,new.entity_id,new.data,monday);
 return new;
end $$;

-- Keep the existing owner checks, Y11 guard, cursor checks and grants.
do $install$
declare original text; patched text;
begin
 original:=pg_get_functiondef('assister_private.y11_close(public.workspaces,date,bigint)'::regprocedure);
 patched:=replace(original,'and pr.id=b.project_id;', $body$and pr.id=b.project_id;
 perform assister_private.y02_append_changes(w.id,gen_random_uuid(),
   jsonb_build_array(jsonb_build_object('entity_type','closed_week','entity_id',day_key,
     'action','upsert','data',v.data)))
 from assister_private.y12_weeks v where v.workspace_id=w.id and v.owner_id=w.owner_id and v.id=day_key;$body$);
 if original=patched then raise exception 'Missing Y11 closing'; end if;
 original:=patched;
 patched:=replace(original,'to_jsonb(a)-''workspace_id''-''owner_id''',$body$
   (to_jsonb(a)-'workspace_id'-'owner_id') || jsonb_build_object('closing',jsonb_build_object(
     'week',day_key,'column',a.column_id,'count',a.carry_count,
     'kind',case when c.is_done then 'archive' when c.kind='current_week' then 'carry' else 'raise' end))$body$);
 if original=patched then raise exception 'Missing Y11 event'; end if;
 execute patched;

 original:=pg_get_functiondef('assister_private.y04_read_snapshot(uuid,bigint,text,text,integer)'::regprocedure);
 patched:=replace(original,'if p_entity_type=''workspace'' then',$body$
 if p_entity_type='closed_week' then
  select coalesce(jsonb_agg(jsonb_build_object('id',t.id,'data',t.data,
    'delete_operation_id',null) order by t.id),'[]'::jsonb) into v_rows
  from (select id,data from assister_private.y12_weeks where workspace_id=p_workspace and owner_id=v_uid
        and (p_after_id is null or id>p_after_id) order by id limit p_limit) t;
 elsif p_entity_type='workspace' then$body$);
 if original=patched then raise exception 'Missing Y04 snapshot'; end if;
 execute patched;

 original:=pg_get_functiondef('assister_private.y08_read_history(uuid,bigint,text,integer)'::regprocedure);
 patched:=replace(original,'''at'',h.state->''updated_at''',$body$
 'at',h.state->'updated_at','closing',h.state->'closing','accepted_week',h.accepted_week,
 'device_at',case when h.accepted_week is not null then h.state->'done_at' end$body$);
 if original=patched then raise exception 'Missing Y08 history'; end if;
 execute patched;
end $install$;

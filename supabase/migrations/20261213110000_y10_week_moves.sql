-- Legacy signatures remain callable for packets already queued before Y10.
create function assister_private.y10_move(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_sort text,
 p_week date, p_inbox boolean, p_change_deadline boolean, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 uid uuid := auth.uid();
 req jsonb;
 prior jsonb;
 result text;
 monday date;
 destination text;
 project text;
 role_kind text;
 source_id text;
 data jsonb;
begin
 select date_trunc('week', statement_timestamp() at time zone
   (case when pending_time_zone_from <= extract(epoch from statement_timestamp())*1000
         then pending_time_zone else time_zone end))::date
 into monday from public.workspaces where id=p_workspace and owner_id=uid for update;
 if not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_card is null or p_column is null or p_sort is null
    or length(p_sort) not between 1 and 10000 or p_week is null or extract(isodow from p_week)<>1
    or p_inbox is null or p_change_deadline is null or (not p_inbox and p_change_deadline)
    or (not p_change_deadline and p_date is not null) or (p_date is null and p_time is not null)
    or (p_time is not null and p_time !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then
   raise exception 'invalid operation' using errcode='22023';
 end if;
 req := jsonb_build_object('version',1,'entity','card','id',p_card,
   'action',case when p_inbox then 'move_inbox' else 'move' end,
   'column',p_column,'sort',p_sort,'week',p_week,'change_deadline',p_change_deadline,'date',p_date,'time',p_time);
 -- Y09 handles deleted targets before we can change a card.
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,uid,req,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
   select request,outcome into strict prior,result from assister_private.y01_operation_receipts
   where workspace_id=p_workspace and operation_id=p_operation and owner_id=uid;
   if prior <> req then return 'conflict'; end if;
   return result;
 end if;
 select c.project_id,c.kind into project,role_kind from public.board_columns c
 join public.projects p on p.workspace_id=c.workspace_id and p.id=c.project_id and p.owner_id=uid
 where c.workspace_id=p_workspace and c.owner_id=uid and c.id=p_column and c.deleted_at is null
   and p.deleted_at is null and p.archived_at is null for update;
 if not found or role_kind not in ('current_week','next_week') or monday is null then
   raise exception 'destination unavailable' using errcode='P0002';
 end if;
 select column_id into source_id from public.cards where workspace_id=p_workspace and owner_id=uid
   and id=p_card and deleted_at is null and archived_week_start is null for update;
 if not found or (source_id is null) <> p_inbox or (not p_inbox and not exists(
   select 1 from public.board_columns where workspace_id=p_workspace and owner_id=uid
     and id=source_id and project_id=project and deleted_at is null)) then
   raise exception 'object unavailable' using errcode='P0002';
 end if;
 -- A previously "next" week can be current when the packet arrives.
 select id into strict destination from public.board_columns where workspace_id=p_workspace and owner_id=uid
   and project_id=project and deleted_at is null
   and kind=case when p_week=monday+7 then 'next_week' else 'current_week' end for update;
 if p_week<monday or exists(select 1 from public.closed_weeks where workspace_id=p_workspace
     and owner_id=uid and week_start=p_week::text) then
   select jsonb_build_object('status','week_closed','card_id',id,'title',title,
     'target_week',p_week,'suggested_week',monday,'column_id',destination)::text into result
     from public.cards where workspace_id=p_workspace and owner_id=uid and id=p_card;
   update assister_private.y01_operation_receipts set outcome=result
     where workspace_id=p_workspace and operation_id=p_operation and owner_id=uid;
   return result;
 end if;
 if p_week>monday+7 then raise exception 'invalid week' using errcode='22023'; end if;
 update public.cards as c set column_id=destination, sort_key=p_sort,
   deadline=case when p_change_deadline then p_date::text else deadline end,
   deadline_time=case when p_change_deadline then p_time else deadline_time end,
   updated_at=(extract(epoch from statement_timestamp())*1000)::bigint
 where c.workspace_id=p_workspace and c.owner_id=uid and c.id=p_card
 returning to_jsonb(c) - 'workspace_id' - 'owner_id' into data;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(
   jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',data)));
 return 'accepted';
end;
$$;
revoke all on function assister_private.y10_move(uuid,uuid,text,text,text,date,boolean,boolean,date,text) from public,anon,authenticated;
grant execute on function assister_private.y10_move(uuid,uuid,text,text,text,date,boolean,boolean,date,text) to authenticated;

create function public.y01_move_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_sort text,p_week date)
returns text language sql set search_path = '' as $$
 select assister_private.y10_move(p_workspace,p_operation,p_card,p_column,p_sort,p_week,false,false,null,null);
$$;
create function public.y01_move_inbox_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_sort text,
 p_change_deadline boolean,p_date date,p_time text,p_week date)
returns text language sql set search_path = '' as $$
 select assister_private.y10_move(p_workspace,p_operation,p_card,p_column,p_sort,p_week,true,p_change_deadline,p_date,p_time);
$$;
revoke all on function public.y01_move_card(uuid,uuid,text,text,text,date),
 public.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text,date) from public,anon,authenticated;
grant execute on function public.y01_move_card(uuid,uuid,text,text,text,date),
 public.y01_move_inbox_card(uuid,uuid,text,text,text,boolean,date,text,date) to authenticated;

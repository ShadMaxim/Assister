-- Same base-62 midpoint as SortKeys.after(last).
create function assister_private.y11_after(last_key text) returns text
language plpgsql immutable set search_path = '' as $$
declare
 digits constant text := '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz';
 prefix text := substring(coalesce(last_key,'') from '^z*');
 digit integer := strpos(digits,substr(last_key,length(prefix)+1,1))-1;
begin
 if digit < 0 then return last_key || 'V'; end if;
 return prefix || substr(digits,1+(coalesce(digit,0)+63)/2,1);
end $$;

-- Only the locked account dispatcher below calls this function.
create function assister_private.y11_close(w public.workspaces, monday date, boundary bigint)
returns void language plpgsql set search_path = '' as $$
declare
 p record;
 c record;
 target text;
 last_key text;
 archived integer;
 carried integer;
 raised integer;
 inbox integer;
 highest bigint := 0;
 winners text[] := '{}';
 day_key text := to_char(monday,'YYYY-MM-DD');
 event jsonb;
 events jsonb[] := '{}';
 bytes integer := 0;
begin
 -- A final null project represents the inbox.
 for p in
  select id,is_pinned,sort_key from (
   select id,is_pinned,sort_key from public.projects where workspace_id=w.id and deleted_at is null
   union all select null,null,null
  ) projects order by is_pinned desc nulls last,sort_key collate "C",id collate "C"
 loop
  archived:=0; carried:=0; raised:=0;
  select id into target from public.board_columns where workspace_id=w.id and project_id=p.id
   and deleted_at is null and kind='current_week' order by sort_key collate "C",id collate "C" limit 1;
  select max(sort_key collate "C") into last_key from public.cards where workspace_id=w.id and column_id=target;
  for c in
   select a.id,a.column_id,a.sort_key,a.is_done,a.carry_count,b.kind,b.sort_key as column_key
   from public.cards a left join public.board_columns b on b.workspace_id=a.workspace_id and b.id=a.column_id
   where a.workspace_id=w.id and a.archived_week_start is null and a.deleted_at is null
    and ((p.id is null and a.column_id is null) or (b.project_id=p.id and b.deleted_at is null))
    and (a.is_done or (target is not null and b.kind in ('current_week','next_week')))
   order by b.sort_key collate "C",b.id collate "C",a.sort_key collate "C",a.id collate "C"
  loop
   if c.is_done then
    archived:=archived+1;
   elsif c.kind='current_week' then
    carried:=carried+1;
    c.carry_count:=c.carry_count+1;
    if c.carry_count>highest then highest:=c.carry_count; winners:='{}'; end if;
    if c.carry_count=highest then winners:=array_append(winners,c.id); end if;
   else
    raised:=raised+1;
    last_key:=assister_private.y11_after(last_key);
    c.sort_key:=last_key;
    c.column_id:=target;
   end if;
   update public.cards a set column_id=c.column_id,sort_key=c.sort_key,carry_count=c.carry_count,
    archived_week_start=case when c.is_done then day_key end,
    archived_sort_key=case when c.is_done then concat_ws(chr(31),coalesce(c.column_key,''),c.sort_key,c.id) end,
    updated_at=boundary
   where a.workspace_id=w.id and a.id=c.id
   returning jsonb_build_object('entity_type','card','entity_id',a.id,'action','upsert',
     'data',to_jsonb(a)-'workspace_id'-'owner_id') into event;
   -- Bound Y02 packets independently of the size of the account. All commit together.
   if bytes+octet_length(event::text)+80>15000000 or cardinality(events)>=10000 then
    perform assister_private.y02_append_changes(w.id,gen_random_uuid(),to_jsonb(events));
    events:='{}'; bytes:=0;
   end if;
   events:=array_append(events,event);
   bytes:=bytes+octet_length(event::text)+80;
  end loop;
  if p.id is null then inbox:=archived;
  else
   insert into public.closed_week_projects(workspace_id,owner_id,week_start,project_id,archived,carried,raised)
   values(w.id,w.owner_id,day_key,p.id,archived,carried,raised);
  end if;
 end loop;
 if cardinality(events)>0 then
  perform assister_private.y02_append_changes(w.id,gen_random_uuid(),to_jsonb(events));
 end if;
 insert into public.closed_weeks(workspace_id,owner_id,week_start,closed_at,archived_count,carried_count,
    raised_count,inbox_archived,most_carried)
 select w.id,w.owner_id,day_key,boundary,coalesce(sum(s.archived),0)+inbox,coalesce(sum(s.carried),0),
    coalesce(sum(s.raised),0),inbox,to_jsonb(winners)::text
 from public.closed_week_projects s where s.workspace_id=w.id and s.week_start=day_key;
 insert into public.week_summary_cards(workspace_id,owner_id,week_start,card_id,title,project_name,carry_count,position)
 select w.id,w.owner_id,day_key,a.id,a.title,pr.name,a.carry_count,x.pos-1
 from unnest(winners) with ordinality x(id,pos)
 join public.cards a on a.workspace_id=w.id and a.id=x.id
 join public.board_columns b on b.workspace_id=w.id and b.id=a.column_id
 join public.projects pr on pr.workspace_id=w.id and pr.id=b.project_id;
end $$;

create function assister_private.y11_catch_up(at_time timestamptz)
returns void language plpgsql set search_path = '' as $$
declare
 w public.workspaces;
 monday date;
 transition_day date;
 boundary timestamptz;
begin
 select * into w from public.workspaces where owner_id=auth.uid() for update;
 if not found or w.time_zone is null then return; end if;
 select coalesce(max(week_start)::date+7,date_trunc('week',w.created_at at time zone w.time_zone)::date)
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
revoke all on function assister_private.y11_after(text),
 assister_private.y11_close(public.workspaces,date,bigint),
 assister_private.y11_catch_up(timestamptz) from public,anon,authenticated;

-- Preserve signatures, grants and existing handlers. Install the guard in the
-- definer itself so direct execution cannot bypass it, even on receipt replay.
do $install$
declare
 f record;
 definition text;
 patched text;
 installed integer:=0;
begin
 for f in select oid,proname from pg_proc where pronamespace='assister_private'::regnamespace
  and prosecdef and (left(proname,4)='y01_' or proname in
   ('y10_move','y02_read_changes','y04_read_snapshot','y08_read_history','ensure_personal_workspace'))
 loop
  definition:=pg_get_functiondef(f.oid);
  patched:=regexp_replace(definition,E'\nbegin\n',E'\nbegin\n perform assister_private.y11_catch_up(statement_timestamp());\n');
  if patched=definition then raise exception 'Missing Y11 guard for %',f.proname; end if;
  if f.proname='y10_move' then
   -- Do not go back to Sunday after switching west.
   patched:=replace(patched,'if p_operation is null', $guard$
    select greatest(monday,max(week_start)::date+7) into monday
    from public.closed_weeks where workspace_id=p_workspace;
    if p_operation is null$guard$);
  end if;
  execute patched;
  installed:=installed+1;
 end loop;
 if installed<>29 then raise exception 'Unexpected Y11 handler count %',installed; end if;
end $install$;
alter function assister_private.y02_read_changes(bigint,integer) volatile;
alter function public.y02_read_changes(bigint,integer) volatile;
alter function assister_private.y04_read_snapshot(uuid,bigint,text,text,integer) volatile;
alter function assister_private.y08_read_history(uuid,bigint,text,integer) volatile;
alter function public.y04_read_snapshot(uuid,bigint,text,text,integer) volatile;

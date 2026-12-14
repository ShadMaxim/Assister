-- Keep card history independent of the retention window of the transport journal.
create table assister_private.y08_history (
 owner_id uuid not null references auth.users(id) on delete cascade,
 workspace_id uuid not null,
 revision bigint not null,
 operation_id uuid,
 kind text not null,
 object_id text not null,
 state jsonb not null,
 primary key(owner_id,workspace_id,revision,kind,object_id)
);
alter table assister_private.y08_history enable row level security;
revoke all on assister_private.y08_history from public,anon,authenticated;
create index y08_previous on assister_private.y08_history(owner_id,workspace_id,kind,object_id,revision desc);

create function assister_private.y08_record() returns trigger
language plpgsql set search_path = '' as $$
begin
 insert into assister_private.y08_history values
 (new.owner_id,new.workspace_id,new.revision,new.operation_id,new.entity_type,new.entity_id,new.data);
 return new;
end $$;
revoke all on function assister_private.y08_record() from public,anon,authenticated;
create trigger y08_record after insert on assister_private.y02_revision_events
 for each row when (new.entity_type in ('card','checklist_item') and new.action='upsert')
 execute function assister_private.y08_record();

insert into assister_private.y08_history
 select owner_id,workspace_id,revision,operation_id,entity_type,entity_id,data
 from assister_private.y02_revision_events
 where entity_type in ('card','checklist_item') and action='upsert';

-- Existing objects without retained events provide a baseline, never a fictional edit.
insert into assister_private.y08_history
 select s.owner_id,s.workspace_id,0,null,s.kind,s.id,s.state from (
  select owner_id,workspace_id,'card' as kind,id,to_jsonb(c)-'owner_id'-'workspace_id' as state from public.cards c
  union all
  select owner_id,workspace_id,'checklist_item',id,to_jsonb(i)-'owner_id'-'workspace_id' from public.checklist_items i
 ) s where not exists (select 1 from assister_private.y08_history h where
 (h.owner_id,h.workspace_id,h.kind,h.object_id)=(s.owner_id,s.workspace_id,s.kind,s.id));

-- History is immutable, so paging up to an already downloaded revision is safe even as the head advances.
create function assister_private.y08_read_history(p_workspace uuid,p_revision bigint,p_after_id text,p_limit integer)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare uid uuid := auth.uid(); result jsonb;
begin
 if uid is null or not exists(select 1 from public.workspaces where id=p_workspace and owner_id=uid)
 then raise exception 'forbidden' using errcode='42501'; end if;
 if p_revision is null or p_revision<0 or p_limit is null or p_limit not between 1 and 200
 then raise exception 'invalid history position' using errcode='22023'; end if;
 select jsonb_build_object('version',1,'workspace_id',p_workspace,'revision',p_revision,
 'rows',coalesce(jsonb_agg(jsonb_build_object('id',h.revision::text,'delete_operation_id',null,
 'data',jsonb_build_object('id',h.revision::text,'operation',h.operation_id,'kind',h.kind,
 'object',h.object_id,'card',case when h.kind='card' then h.object_id else h.state->>'card_id' end,
 'at',h.state->'updated_at','changes',coalesce(diff.changes,'{}'::jsonb))) order by h.revision),'[]'::jsonb))
 into result from (
 select * from assister_private.y08_history where owner_id=uid and workspace_id=p_workspace
 and revision>greatest(0,coalesce(p_after_id::bigint,0)) and revision<=p_revision order by revision limit p_limit
 ) h left join lateral (
 select state from assister_private.y08_history x where
 (x.owner_id,x.workspace_id,x.kind,x.object_id)=(h.owner_id,h.workspace_id,h.kind,h.object_id)
 and x.revision<h.revision order by revision desc limit 1
 ) prev on true cross join lateral (
 select jsonb_object_agg(k,jsonb_build_array(prev.state->k,h.state->k)) changes
 from jsonb_object_keys(h.state) k
 where k in ('title','description','column_id','sort_key','is_done','deadline','deadline_time','recurrence_id')
 and prev.state->k is distinct from h.state->k
 and (prev.state is not null or k='title' or h.state->>k not in ('','false'))
 ) diff;
 return result;
end $$;
revoke all on function assister_private.y08_read_history(uuid,bigint,text,integer) from public,anon,authenticated;
grant execute on function assister_private.y08_read_history(uuid,bigint,text,integer) to authenticated;

create or replace function public.y04_read_snapshot(
 p_workspace uuid,p_revision bigint,p_entity_type text,p_after_id text,p_limit integer
) returns jsonb language sql stable security invoker set search_path = '' as $$
 select case when p_entity_type='history' then
 assister_private.y08_read_history(p_workspace,p_revision,p_after_id,p_limit)
 else assister_private.y04_read_snapshot(p_workspace,p_revision,p_entity_type,p_after_id,p_limit) end;
$$;

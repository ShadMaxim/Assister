-- Y04: page an account's current data at one Y02 revision. Each request reads its
-- revision and rows under the same statement snapshot. A different head requires
-- a fresh snapshot; the client continues from the old local state in the meantime.
create function assister_private.y04_read_snapshot(
 p_workspace uuid, p_revision bigint, p_entity_type text, p_after_id text, p_limit integer
)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid();
 v_head bigint;
 v_rows jsonb;
 v_table text;
begin
 if v_uid is null or not exists (
   select 1 from public.workspaces w where w.owner_id=v_uid and w.id=p_workspace
 ) then
  raise exception 'forbidden' using errcode='42501';
 end if;

 if p_revision<0 or p_limit is null or p_limit not between 1 and 200 then
  raise exception 'invalid snapshot position' using errcode='22023';
 end if;
 select coalesce((select h.last_revision from assister_private.y02_revision_heads h
                  where h.owner_id=v_uid),0) into v_head;
 if p_revision is not null and p_revision<>v_head then
  raise sqlstate 'PT409' using message='snapshot_revision_changed';
 end if;

 if p_entity_type='workspace' then
  select coalesce(jsonb_agg(jsonb_build_object('id',w.id,'data',to_jsonb(w)-'owner_id',
                                              'delete_operation_id',null)), '[]'::jsonb)
  into v_rows
  from public.workspaces w
  where w.owner_id=v_uid and w.id=p_workspace
    and (p_after_id is null or w.id::text>p_after_id);
 else
  v_table := case p_entity_type
   when 'project' then 'projects'
   when 'column' then 'board_columns'
   when 'card' then 'cards'
   when 'checklist_item' then 'checklist_items'
   when 'label' then 'labels'
   when 'card_label' then 'card_labels'
   when 'card_link' then 'card_links'
   when 'comment' then 'card_comments'
  end;
  if v_table is null then
   raise exception 'invalid snapshot entity' using errcode='22023';
  end if;

  execute pg_catalog.format($page$
   select coalesce(jsonb_agg(jsonb_build_object(
      'id',t.id,
      'data',to_jsonb(t)-'owner_id'-'workspace_id',
      'delete_operation_id',case when $5='card' and t.deleted_at is not null then (
        select case when e.action='delete' then e.operation_id end
        from assister_private.y02_revision_events e
        where e.owner_id=$1 and e.workspace_id=$2 and e.entity_type='card' and e.entity_id=t.id
        order by e.revision desc limit 1
      ) end
    ) order by t.id),'[]'::jsonb)
    from (
     select * from public.%I
     where owner_id=$1 and workspace_id=$2 and ($3 is null or id>$3)
     order by id limit $4
    ) t
  $page$, v_table) into v_rows using v_uid,p_workspace,p_after_id,p_limit,p_entity_type;
 end if;

 return jsonb_build_object('version',1,'workspace_id',p_workspace,'revision',v_head,'rows',v_rows);
end $$;

revoke all on function assister_private.y04_read_snapshot(uuid,bigint,text,text,integer) from public,anon,authenticated;
grant execute on function assister_private.y04_read_snapshot(uuid,bigint,text,text,integer) to authenticated;

create function public.y04_read_snapshot(
 p_workspace uuid, p_revision bigint, p_entity_type text, p_after_id text, p_limit integer
)
returns jsonb language sql stable security invoker set search_path = '' as $$
 select assister_private.y04_read_snapshot(p_workspace,p_revision,p_entity_type,p_after_id,p_limit);
$$;

revoke all on function public.y04_read_snapshot(uuid,bigint,text,text,integer) from public,anon,authenticated;
grant execute on function public.y04_read_snapshot(uuid,bigint,text,text,integer) to authenticated;

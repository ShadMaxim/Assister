-- Y01 handlers lock the workspace and use INSERT ... ON CONFLICT DO NOTHING
-- followed by receipt replay. Route a deleted target through that same replay
-- branch before the handler can mutate a child or append a revision.
create function assister_private.y09_deleted_target() returns trigger
language plpgsql set search_path = '' as $$
declare
 r jsonb := new.request;
 target text;
 result jsonb;
begin
 case r->>'entity'
 when 'card' then
   if r->>'action' in ('restore','delete','create') then return new; end if;
   target := r->>'id';
 when 'checklist_item', 'card_link' then
   if r->>'action' = 'create' then target := r#>>'{payload,card_id}';
   elsif r->>'entity' = 'checklist_item' then
     select card_id into target from public.checklist_items
      where workspace_id=new.workspace_id and owner_id=new.owner_id and id=r->>'id';
   else
     select card_id into target from public.card_links
      where workspace_id=new.workspace_id and owner_id=new.owner_id and id=r->>'id';
   end if;
   -- An earlier rejected create never inserted the child.
   if target is null then
     select request#>>'{payload,card_id}' into target
       from assister_private.y01_operation_receipts
      where workspace_id=new.workspace_id and owner_id=new.owner_id
        and request->>'entity'=r->>'entity' and request->>'id'=r->>'id'
        and request->>'action'='create' and outcome like '{%' limit 1;
   end if;
 when 'comment','card_label','label_assignment' then target := r->>'card';
 when 'recurring_instance' then target := r->>'template';
 else return new;
 end case;
 select jsonb_build_object('status','card_deleted','card_id',id,'deleted_at',deleted_at,
                           'title',title,'column_id',column_id)
 into result from public.cards where workspace_id=new.workspace_id and owner_id=new.owner_id
   and id=target and deleted_at is not null;
 if not found then return new; end if;

 -- The nested insert has a JSON outcome and cannot fire this trigger again.
 -- An existing receipt always wins, including an acceptance before deletion.
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(new.workspace_id,new.operation_id,new.owner_id,r,result::text)
 on conflict(workspace_id,operation_id) do nothing;
 return null;
end;
$$;
revoke all on function assister_private.y09_deleted_target() from public,anon,authenticated;
create trigger y09_deleted_target before insert on assister_private.y01_operation_receipts
 for each row when (new.outcome in ('pending','accepted'))
 execute function assister_private.y09_deleted_target();

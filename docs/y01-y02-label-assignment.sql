-- Experimental label assignment for Y01/Y02; NOT a migration. Label creation/normalization remains separate.
create function assister_private.y01_assign_label(p_workspace uuid,p_operation uuid,p_card text,p_label text,p_link text,p_assigned boolean)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_result jsonb; v_link public.card_labels%rowtype; v_now bigint; v_changed boolean:=false;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_card is null or length(p_card) not between 1 and 512 or p_label is null or length(p_label) not between 1 and 512 or p_link is null or length(p_link) not between 1 and 512 or p_assigned is null then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','card_label','card',p_card,'label',p_label,'link',p_link,'assigned',p_assigned);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'pending') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return jsonb_build_object('status','conflict'); end if; return v_outcome::jsonb; end if;
 perform 1 from public.cards c join public.board_columns b on b.workspace_id=c.workspace_id and b.owner_id=c.owner_id and b.id=c.column_id join public.projects p on p.workspace_id=b.workspace_id and p.owner_id=b.owner_id and p.id=b.project_id
 where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null and c.archived_week_start is null and b.deleted_at is null and p.deleted_at is null and p.archived_at is null for update of c,b,p;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform 1 from public.labels where workspace_id=p_workspace and owner_id=v_uid and id=p_label and deleted_at is null for update;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 select * into v_link from public.card_labels where workspace_id=p_workspace and owner_id=v_uid and card_id=p_card and label_id=p_label for update;
 v_now:=(extract(epoch from statement_timestamp())*1000)::bigint;
 if not found and p_assigned then
  insert into public.card_labels(workspace_id,owner_id,id,card_id,label_id,created_at,updated_at) values(p_workspace,v_uid,p_link,p_card,p_label,v_now,v_now) on conflict(workspace_id,id) do nothing returning * into v_link;
  if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
  v_changed:=true;
 elsif found and p_assigned and v_link.deleted_at is not null then
  update public.card_labels set deleted_at=null,updated_at=v_now where workspace_id=p_workspace and id=v_link.id returning * into v_link; v_changed:=true;
 elsif found and not p_assigned and v_link.deleted_at is null then
  update public.card_labels set deleted_at=v_now,updated_at=v_now where workspace_id=p_workspace and id=v_link.id returning * into v_link; v_changed:=true;
 end if;
 if v_changed then
  perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card_label','entity_id',v_link.id,'action',case when p_assigned then 'upsert' else 'delete' end,'data',case when p_assigned then to_jsonb(v_link)-'workspace_id'-'owner_id' else null end)));
 end if;
 v_result:=jsonb_build_object('status','accepted','link_id',v_link.id);
 update assister_private.y01_operation_receipts set outcome=v_result::text where workspace_id=p_workspace and operation_id=p_operation;
 return v_result;
end $$;
revoke all on function assister_private.y01_assign_label(uuid,uuid,text,text,text,boolean) from public,anon,authenticated;
grant execute on function assister_private.y01_assign_label(uuid,uuid,text,text,text,boolean) to authenticated;
create function public.y01_assign_label(p_workspace uuid,p_operation uuid,p_card text,p_label text,p_link text,p_assigned boolean) returns jsonb language sql security invoker set search_path = '' as $$ select assister_private.y01_assign_label(p_workspace,p_operation,p_card,p_label,p_link,p_assigned); $$;
revoke all on function public.y01_assign_label(uuid,uuid,text,text,text,boolean) from public,anon,authenticated;
grant execute on function public.y01_assign_label(uuid,uuid,text,text,text,boolean) to authenticated;

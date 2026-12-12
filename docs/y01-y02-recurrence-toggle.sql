-- Experimental Y01/Y02 recurrence toggle. NOT a migration.
create function assister_private.y01_set_card_recurrence(p_workspace uuid,p_operation uuid,p_card text,p_enabled boolean)
returns text language plpgsql security definer set search_path = '' as $$
declare v_uid uuid:=auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text; v_data jsonb;
begin
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then raise exception 'forbidden' using errcode='42501'; end if;
 if p_operation is null or p_card is null or length(p_card) not between 1 and 512 or p_enabled is null then raise exception 'invalid operation' using errcode='22023'; end if;
 v_request:=jsonb_build_object('version',1,'entity','card','id',p_card,'action','set_recurrence','enabled',p_enabled);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome) values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid; if v_prior<>v_request then return 'conflict'; end if; return v_outcome; end if;
 update public.cards as c set recurrence_id=case when p_enabled then p_card else null end,recurrence_week_start=null,updated_at=(extract(epoch from statement_timestamp())*1000)::bigint where c.workspace_id=p_workspace and c.owner_id=v_uid and c.id=p_card and c.deleted_at is null returning to_jsonb(c)-'workspace_id'-'owner_id' into v_data;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 perform assister_private.y02_append_changes(p_workspace,p_operation,jsonb_build_array(jsonb_build_object('entity_type','card','entity_id',p_card,'action','upsert','data',v_data)));
 return 'accepted';
end $$;
revoke all on function assister_private.y01_set_card_recurrence(uuid,uuid,text,boolean) from public,anon,authenticated;
grant execute on function assister_private.y01_set_card_recurrence(uuid,uuid,text,boolean) to authenticated;
create function public.y01_set_card_recurrence(p_workspace uuid,p_operation uuid,p_card text,p_enabled boolean) returns text language sql security invoker set search_path = '' as $$ select assister_private.y01_set_card_recurrence(p_workspace,p_operation,p_card,p_enabled); $$;
revoke all on function public.y01_set_card_recurrence(uuid,uuid,text,boolean) from public,anon,authenticated;
grant execute on function public.y01_set_card_recurrence(uuid,uuid,text,boolean) to authenticated;

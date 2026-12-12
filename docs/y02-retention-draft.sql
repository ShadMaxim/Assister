-- Experimental retention test helper. NOT a migration; never prune real history
-- before a safe initial snapshot and pending-change recovery are implemented.
-- This function is deliberately test-only and has no client grant. The floor is
-- advanced in the same transaction as deletion, and only at complete groups.
create function assister_private.y02_prune_changes_for_test(p_owner uuid,p_through bigint)
returns text language plpgsql security definer set search_path = '' as $$
declare v_head bigint; v_floor bigint; v_index integer; v_count integer; v_deleted bigint;
begin
 if current_setting('assister.y02_retention_test',true) is distinct from 'rollback-only' then
  raise exception 'experimental retention must not be deployed' using errcode='0A000';
 end if;
 if p_owner is null or p_through is null or p_through<0 then raise exception 'invalid cursor' using errcode='22023'; end if;
 select h.last_revision,h.min_after_revision into v_head,v_floor from assister_private.y02_revision_heads h where h.owner_id=p_owner for update;
 if not found then raise exception 'account unavailable' using errcode='P0002'; end if;
 if p_through<=v_floor then return 'unchanged'; end if;
 if p_through>v_head then raise exception 'invalid cursor' using errcode='22023'; end if;
 select e.event_index,e.event_count into v_index,v_count from assister_private.y02_revision_events e
 where e.owner_id=p_owner and e.revision=p_through;
 if not found or v_index<>v_count-1 then raise exception 'incomplete group' using errcode='22023'; end if;
 delete from assister_private.y02_revision_events e where e.owner_id=p_owner and e.revision<=p_through;
 get diagnostics v_deleted = row_count;
 if v_deleted<>p_through-v_floor then raise exception 'revision gap' using errcode='P0002'; end if;
 update assister_private.y02_revision_heads set min_after_revision=p_through where owner_id=p_owner;
 return 'pruned';
end $$;
revoke all on function assister_private.y02_prune_changes_for_test(uuid,bigint) from public,anon,authenticated;

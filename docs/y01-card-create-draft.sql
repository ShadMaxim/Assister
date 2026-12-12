-- Y01 experiment only; requires y01-card-text-draft.sql. NOT a migration.
-- Covers basic cards only; recurring cards and existing-data import need separate work.
create function assister_private.y01_create_card(
 p_workspace uuid, p_operation uuid, p_card text, p_column text, p_title text,
 p_sort text, p_source text, p_created bigint, p_date date, p_time text
) returns text language plpgsql security definer set search_path = '' as $$
declare
 v_uid uuid := auth.uid(); v_request jsonb; v_prior jsonb; v_outcome text;
 v_project text; v_now bigint;
begin
 -- Serialize participating operations for this workspace before touching receipts or data.
 perform 1 from public.workspaces where id=p_workspace and owner_id=v_uid for update;
 if v_uid is null or not found then
  raise exception 'forbidden' using errcode='42501';
 end if;
 if p_operation is null or p_card is null or length(p_card)=0 or length(p_card)>512
    or (p_column is not null and (length(p_column)=0 or length(p_column)>512))
    or p_title is null or length(trim(p_title))=0 or length(p_title)>10000
    or p_sort is null or length(p_sort)=0 or length(p_sort)>10000
    or p_source is null or p_source not in ('manual','voice') or p_created is null or p_created<0
    or (p_date is null and p_time is not null)
    or (p_time is not null and p_time !~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$') then
  raise exception 'invalid operation' using errcode='22023';
 end if;
 v_request := jsonb_build_object('version',1,'entity','card','id',p_card,'action','create',
   'column',p_column,'title',p_title,'sort',p_sort,'source',p_source,'created_at',p_created,'date',p_date,'time',p_time);
 insert into assister_private.y01_operation_receipts(workspace_id,operation_id,owner_id,request,outcome)
 values(p_workspace,p_operation,v_uid,v_request,'accepted') on conflict(workspace_id,operation_id) do nothing;
 if not found then
  select request,outcome into strict v_prior,v_outcome from assister_private.y01_operation_receipts
  where workspace_id=p_workspace and operation_id=p_operation and owner_id=v_uid;
  if v_prior <> v_request then return 'conflict'; end if;
  return v_outcome;
 end if;
 if p_column is not null then
  -- Same order as current move experiment; global locking order remains undecided.
  select project_id into v_project from public.board_columns where workspace_id=p_workspace and owner_id=v_uid
   and id=p_column and deleted_at is null for update;
  if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
  perform 1 from public.projects where workspace_id=p_workspace and owner_id=v_uid and id=v_project
   and deleted_at is null and archived_at is null for update;
  if not found then raise exception 'destination unavailable' using errcode='P0002'; end if;
 end if;
 v_now := (extract(epoch from statement_timestamp())*1000)::bigint;
 insert into public.cards(workspace_id,owner_id,id,column_id,title,description,sort_key,is_done,done_at,
  deadline,deadline_time,carry_count,archived_week_start,created_at,updated_at,deleted_at,source)
 values(p_workspace,v_uid,p_card,p_column,p_title,'',p_sort,false,null,
  case when p_date is null then null else to_char(p_date,'YYYY-MM-DD') end,p_time,0,null,p_created,v_now,null,p_source)
 on conflict(workspace_id,id) do nothing;
 if not found then raise exception 'object unavailable' using errcode='P0002'; end if;
 return 'accepted';
end;
$$;
revoke all on function assister_private.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) from public, anon, authenticated;
grant execute on function assister_private.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) to authenticated;
create function public.y01_create_card(p_workspace uuid,p_operation uuid,p_card text,p_column text,p_title text,p_sort text,p_source text,p_created bigint,p_date date,p_time text)
returns text language sql security invoker set search_path = '' as $$
 select assister_private.y01_create_card(p_workspace,p_operation,p_card,p_column,p_title,p_sort,p_source,p_created,p_date,p_time);
$$;
revoke all on function public.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) from public, anon, authenticated;
grant execute on function public.y01_create_card(uuid,uuid,text,text,text,text,text,bigint,date,text) to authenticated;

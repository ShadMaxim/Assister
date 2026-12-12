-- EXPERIMENT ONLY: NOT A MIGRATION. Do not apply until every supported write has
-- a verified, authorized Y01 handler that appends Y02 revisions atomically.
-- H02 must use the accompanying journal-aware implementation before activation.
do $$
declare
 t text; v_table regclass; col text; role_name text; privilege_name text;
begin
 -- Deliberate opt-in for rollback-only tests; not an activation mechanism.
 if current_setting('assister.y02_hardening_test',true) is distinct from 'rollback-only' then
  raise exception 'experimental hardening must not be deployed' using errcode='0A000';
 end if;
 foreach t in array array['workspaces','projects','board_columns','cards','checklist_items',
   'labels','card_labels','card_links','card_comments','closed_weeks','closed_week_projects','week_summary_cards'] loop
  v_table:=to_regclass(format('public.%I',t));
  if v_table is null then raise exception 'missing protected table: %',t using errcode='42P01'; end if;
  execute format('revoke insert, update, delete, truncate, references, trigger on table %s from public, anon, authenticated',v_table);
  -- Table revocation alone does not remove independent column-level grants.
  for col in select a.attname from pg_catalog.pg_attribute a
    where a.attrelid=v_table and a.attnum>0 and not a.attisdropped loop
   execute format('revoke insert (%1$I), update (%1$I), references (%1$I) on table %2$s from public, anon, authenticated',col,v_table);
  end loop;
  -- Fail closed if privileges are inherited through some other role.
  foreach role_name in array array['anon','authenticated'] loop
   foreach privilege_name in array array['INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER'] loop
    if has_table_privilege(role_name,v_table,privilege_name) then
     raise exception 'remaining % privilege for % on %',privilege_name,role_name,v_table using errcode='42501';
    end if;
   end loop;
   foreach privilege_name in array array['INSERT','UPDATE','REFERENCES'] loop
    if has_any_column_privilege(role_name,v_table,privilege_name) then
     raise exception 'remaining column % privilege for % on %',privilege_name,role_name,v_table using errcode='42501';
    end if;
   end loop;
  end loop;
 end loop;
end $$;

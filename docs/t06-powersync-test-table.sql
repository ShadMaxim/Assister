begin;
create table public.t06_powersync_cards (
    id uuid primary key,
    owner_id uuid not null default auth.uid(),
    title text not null,
    updated_at timestamptz not null default now()
);
alter table public.t06_powersync_cards enable row level security;
revoke all on public.t06_powersync_cards from public, anon, authenticated;
grant select, insert, update, delete on public.t06_powersync_cards to authenticated;
create policy t06_ps_select on public.t06_powersync_cards for select to authenticated using (owner_id = (select auth.uid()));
create policy t06_ps_insert on public.t06_powersync_cards for insert to authenticated with check (owner_id = (select auth.uid()));
create policy t06_ps_update on public.t06_powersync_cards for update to authenticated using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));
create policy t06_ps_delete on public.t06_powersync_cards for delete to authenticated using (owner_id = (select auth.uid()));
commit;

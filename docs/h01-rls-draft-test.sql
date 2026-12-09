begin;
-- H01 draft: ownership boundaries; do not apply until verified.
create table public.workspaces (
 id uuid primary key default gen_random_uuid(),
 owner_id uuid not null unique references auth.users(id) on delete cascade,
 created_at timestamptz not null default now(),
 unique(id, owner_id)
);

alter table public.workspaces enable row level security;
revoke all on public.workspaces from anon, authenticated;
grant select, insert, update, delete on public.workspaces to authenticated;
create policy workspaces_select on public.workspaces for select to authenticated using ((select auth.uid()) = owner_id);
create policy workspaces_insert on public.workspaces for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy workspaces_update on public.workspaces for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy workspaces_delete on public.workspaces for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.projects (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  name text not null,
  sort_key text not null,
  is_pinned boolean not null,
  color text not null default 'green',
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  archived_at bigint,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index projects_owner_idx on public.projects(owner_id, workspace_id);

alter table public.projects enable row level security;
revoke all on public.projects from anon, authenticated;
grant select, insert, update, delete on public.projects to authenticated;
create policy projects_select on public.projects for select to authenticated using ((select auth.uid()) = owner_id);
create policy projects_insert on public.projects for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy projects_update on public.projects for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy projects_delete on public.projects for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.board_columns (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  project_id text not null,
  title text not null,
  kind text not null,
  sort_key text not null,
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index board_columns_owner_idx on public.board_columns(owner_id, workspace_id);

create index board_columns_project_id_idx on public.board_columns(workspace_id, project_id);

alter table public.board_columns enable row level security;
revoke all on public.board_columns from anon, authenticated;
grant select, insert, update, delete on public.board_columns to authenticated;
create policy board_columns_select on public.board_columns for select to authenticated using ((select auth.uid()) = owner_id);
create policy board_columns_insert on public.board_columns for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy board_columns_update on public.board_columns for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy board_columns_delete on public.board_columns for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.cards (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  column_id text,
  title text not null,
  description text not null,
  sort_key text not null,
  is_done boolean not null,
  done_at bigint,
  deadline text,
  carry_count bigint not null,
  archived_week_start text,
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  archived_sort_key text,
  source text not null default 'manual',
  recurrence_id text,
  recurrence_week_start text,
  deadline_time text,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index cards_owner_idx on public.cards(owner_id, workspace_id);

create index cards_column_id_idx on public.cards(workspace_id, column_id);

create index cards_archived_week_start_idx on public.cards(workspace_id, archived_week_start);

create unique index cards_recurrence_id_recurrence_week_start_idx on public.cards(workspace_id, recurrence_id, recurrence_week_start);

alter table public.cards enable row level security;
revoke all on public.cards from anon, authenticated;
grant select, insert, update, delete on public.cards to authenticated;
create policy cards_select on public.cards for select to authenticated using ((select auth.uid()) = owner_id);
create policy cards_insert on public.cards for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy cards_update on public.cards for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy cards_delete on public.cards for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.checklist_items (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  card_id text not null,
  title text not null,
  sort_key text not null,
  is_done boolean not null,
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index checklist_items_owner_idx on public.checklist_items(owner_id, workspace_id);

create index checklist_items_card_id_idx on public.checklist_items(workspace_id, card_id);

alter table public.checklist_items enable row level security;
revoke all on public.checklist_items from anon, authenticated;
grant select, insert, update, delete on public.checklist_items to authenticated;
create policy checklist_items_select on public.checklist_items for select to authenticated using ((select auth.uid()) = owner_id);
create policy checklist_items_insert on public.checklist_items for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy checklist_items_update on public.checklist_items for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy checklist_items_delete on public.checklist_items for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.labels (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  name text not null,
  normalized_name text not null,
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index labels_owner_idx on public.labels(owner_id, workspace_id);

create unique index labels_normalized_name_idx on public.labels(workspace_id, normalized_name);

alter table public.labels enable row level security;
revoke all on public.labels from anon, authenticated;
grant select, insert, update, delete on public.labels to authenticated;
create policy labels_select on public.labels for select to authenticated using ((select auth.uid()) = owner_id);
create policy labels_insert on public.labels for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy labels_update on public.labels for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy labels_delete on public.labels for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.card_labels (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  card_id text not null,
  label_id text not null,
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index card_labels_owner_idx on public.card_labels(owner_id, workspace_id);

create unique index card_labels_card_id_label_id_idx on public.card_labels(workspace_id, card_id, label_id);

create index card_labels_label_id_idx on public.card_labels(workspace_id, label_id);

alter table public.card_labels enable row level security;
revoke all on public.card_labels from anon, authenticated;
grant select, insert, update, delete on public.card_labels to authenticated;
create policy card_labels_select on public.card_labels for select to authenticated using ((select auth.uid()) = owner_id);
create policy card_labels_insert on public.card_labels for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy card_labels_update on public.card_labels for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy card_labels_delete on public.card_labels for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.card_links (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  card_id text not null,
  title text not null,
  url text not null,
  sort_key text not null,
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index card_links_owner_idx on public.card_links(owner_id, workspace_id);

create index card_links_card_id_idx on public.card_links(workspace_id, card_id);

alter table public.card_links enable row level security;
revoke all on public.card_links from anon, authenticated;
grant select, insert, update, delete on public.card_links to authenticated;
create policy card_links_select on public.card_links for select to authenticated using ((select auth.uid()) = owner_id);
create policy card_links_insert on public.card_links for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy card_links_update on public.card_links for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy card_links_delete on public.card_links for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.card_comments (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  id text not null,
  card_id text not null,
  text text not null,
  author_id text not null,
  created_at bigint not null,
  updated_at bigint not null,
  deleted_at bigint,
  primary key (workspace_id, id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index card_comments_owner_idx on public.card_comments(owner_id, workspace_id);

create index card_comments_card_id_idx on public.card_comments(workspace_id, card_id);

alter table public.card_comments enable row level security;
revoke all on public.card_comments from anon, authenticated;
grant select, insert, update, delete on public.card_comments to authenticated;
create policy card_comments_select on public.card_comments for select to authenticated using ((select auth.uid()) = owner_id);
create policy card_comments_insert on public.card_comments for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy card_comments_update on public.card_comments for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy card_comments_delete on public.card_comments for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.closed_weeks (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  week_start text not null,
  closed_at bigint not null,
  archived_count bigint not null,
  carried_count bigint not null,
  raised_count bigint not null,
  inbox_archived bigint not null default 0,
  most_carried text not null default '[]',
  primary key (workspace_id, week_start),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index closed_weeks_owner_idx on public.closed_weeks(owner_id, workspace_id);

alter table public.closed_weeks enable row level security;
revoke all on public.closed_weeks from anon, authenticated;
grant select, insert, update, delete on public.closed_weeks to authenticated;
create policy closed_weeks_select on public.closed_weeks for select to authenticated using ((select auth.uid()) = owner_id);
create policy closed_weeks_insert on public.closed_weeks for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy closed_weeks_update on public.closed_weeks for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy closed_weeks_delete on public.closed_weeks for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.week_summary_cards (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  week_start text not null,
  card_id text not null,
  title text not null,
  project_name text not null,
  carry_count bigint not null,
  position bigint not null,
  primary key (workspace_id, week_start, card_id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index week_summary_cards_owner_idx on public.week_summary_cards(owner_id, workspace_id);

alter table public.week_summary_cards enable row level security;
revoke all on public.week_summary_cards from anon, authenticated;
grant select, insert, update, delete on public.week_summary_cards to authenticated;
create policy week_summary_cards_select on public.week_summary_cards for select to authenticated using ((select auth.uid()) = owner_id);
create policy week_summary_cards_insert on public.week_summary_cards for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy week_summary_cards_update on public.week_summary_cards for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy week_summary_cards_delete on public.week_summary_cards for delete to authenticated using ((select auth.uid()) = owner_id);

create table public.closed_week_projects (
  workspace_id uuid not null,
  owner_id uuid not null default auth.uid(),
  week_start text not null,
  project_id text not null,
  archived bigint not null,
  carried bigint not null,
  raised bigint not null,
  primary key (workspace_id, week_start, project_id),
  foreign key (workspace_id, owner_id) references public.workspaces(id, owner_id) on delete cascade
);

create index closed_week_projects_owner_idx on public.closed_week_projects(owner_id, workspace_id);

alter table public.closed_week_projects enable row level security;
revoke all on public.closed_week_projects from anon, authenticated;
grant select, insert, update, delete on public.closed_week_projects to authenticated;
create policy closed_week_projects_select on public.closed_week_projects for select to authenticated using ((select auth.uid()) = owner_id);
create policy closed_week_projects_insert on public.closed_week_projects for insert to authenticated with check ((select auth.uid()) = owner_id);
create policy closed_week_projects_update on public.closed_week_projects for update to authenticated using ((select auth.uid()) = owner_id) with check ((select auth.uid()) = owner_id);
create policy closed_week_projects_delete on public.closed_week_projects for delete to authenticated using ((select auth.uid()) = owner_id);

insert into auth.users(id) values ('11111111-aaaa-4aaa-8aaa-111111111111'), ('22222222-bbbb-4bbb-8bbb-222222222222');
insert into public.workspaces(id,owner_id) values ('33333333-aaaa-4aaa-8aaa-333333333333','11111111-aaaa-4aaa-8aaa-111111111111');
set local role authenticated;
select set_config('request.jwt.claim.sub','11111111-aaaa-4aaa-8aaa-111111111111',true);
insert into public.projects (workspace_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test',false,0,0);
insert into public.board_columns (workspace_id,id,project_id,title,kind,sort_key,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test','test','test',0,0);
insert into public.cards (workspace_id,id,title,description,sort_key,is_done,carry_count,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test','test',false,0,0,0);
insert into public.checklist_items (workspace_id,id,card_id,title,sort_key,is_done,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test','test',false,0,0);
insert into public.labels (workspace_id,id,name,normalized_name,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test',0,0);
insert into public.card_labels (workspace_id,id,card_id,label_id,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test',0,0);
insert into public.card_links (workspace_id,id,card_id,title,url,sort_key,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test','test','test',0,0);
insert into public.card_comments (workspace_id,id,card_id,text,author_id,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test','test',0,0);
insert into public.closed_weeks (workspace_id,week_start,closed_at,archived_count,carried_count,raised_count) values ('33333333-aaaa-4aaa-8aaa-333333333333','test',0,0,0,0);
insert into public.week_summary_cards (workspace_id,week_start,card_id,title,project_name,carry_count,position) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test','test','test',0,0);
insert into public.closed_week_projects (workspace_id,week_start,project_id,archived,carried,raised) values ('33333333-aaaa-4aaa-8aaa-333333333333','test','test',0,0,0);
do $$ declare n text; c int; begin foreach n in array array['projects','board_columns','cards','checklist_items','labels','card_labels','card_links','card_comments','closed_weeks','week_summary_cards','closed_week_projects'] loop execute format('select count(*) from public.%I',n) into c; if c != 1 then raise exception 'owner select failed %',n; end if; end loop; end $$;
select set_config('request.jwt.claim.sub','22222222-bbbb-4bbb-8bbb-222222222222',true);
do $$ declare n text; c int; begin foreach n in array array['projects','board_columns','cards','checklist_items','labels','card_labels','card_links','card_comments','closed_weeks','week_summary_cards','closed_week_projects'] loop execute format('select count(*) from public.%I',n) into c; if c != 0 then raise exception 'foreign select leaked %',n; end if; execute format('delete from public.%I',n); get diagnostics c = row_count; if c != 0 then raise exception 'foreign delete succeeded %',n; end if; execute format('update public.%I set owner_id = owner_id',n); get diagnostics c = row_count; if c != 0 then raise exception 'foreign update succeeded %',n; end if; end loop; end $$;
do $$ begin begin insert into public.projects(workspace_id,owner_id,id,name,sort_key,is_pinned,created_at,updated_at) values ('33333333-aaaa-4aaa-8aaa-333333333333','11111111-aaaa-4aaa-8aaa-111111111111','forged','x','x',false,0,0); raise exception 'forged insert succeeded'; exception when insufficient_privilege then null; end; end $$;
select set_config('request.jwt.claim.sub','11111111-aaaa-4aaa-8aaa-111111111111',true);
do $$ begin begin update public.projects set owner_id='22222222-bbbb-4bbb-8bbb-222222222222'; raise exception 'owner change succeeded'; exception when insufficient_privilege then null; end; end $$;
reset role; rollback;
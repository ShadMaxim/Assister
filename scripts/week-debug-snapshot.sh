#!/bin/sh
# Снимок базы отладочного профиля для сравнения до и после перезапуска (W12).
# Использование: scripts/week-debug-snapshot.sh <папка профиля> <имя снимка>
# Снимок пишется в <папка профиля>/snapshots/<имя>.txt. База открывается только для чтения.
set -eu
profile="$1"; name="$2"
db="$profile/Library/Application Support/Assister/assister-room.db"
[ -f "$db" ] || { echo "Нет базы: $db" >&2; exit 1; }
mkdir -p "$profile/snapshots"
out="$profile/snapshots/$name.txt"
sqlite3 -readonly -header "file:$db?mode=ro" <<SQL > "$out"
.print '# projects'
SELECT id, name, sort_key, archived_at IS NOT NULL AS archived, deleted_at IS NOT NULL AS deleted FROM projects ORDER BY sort_key, id;
.print '# columns'
SELECT c.id, p.name AS project, c.title, c.kind, c.sort_key, c.deleted_at IS NOT NULL AS deleted FROM board_columns c JOIN projects p ON p.id = c.project_id ORDER BY p.sort_key, c.sort_key, c.id;
.print '# cards'
SELECT k.id, k.title, c.title AS column_title, k.sort_key, k.is_done, k.done_at IS NOT NULL AS has_done_at, k.carry_count, k.archived_week_start, k.archived_sort_key, k.deadline, k.deleted_at IS NOT NULL AS deleted
FROM cards k JOIN board_columns c ON c.id = k.column_id ORDER BY c.sort_key, k.archived_week_start, k.sort_key, k.id;
.print '# checklist'
SELECT card_id, id, title, sort_key, is_done, deleted_at IS NOT NULL AS deleted FROM checklist_items ORDER BY card_id, sort_key, id;
.print '# closed_weeks'
SELECT week_start, archived_count, carried_count, raised_count FROM closed_weeks ORDER BY week_start;
.print '# closed_week_projects'
SELECT week_start, project_id, archived, carried, raised FROM closed_week_projects ORDER BY week_start, project_id;
.print '# meta'
SELECT key, value FROM meta ORDER BY key;
SQL
echo "$out"

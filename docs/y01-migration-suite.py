#!/usr/bin/env python3
"""Run the Y01/Y02 SQL fixtures against the Y01 migration text instead of the drafts.

Each fixture keeps its own transaction header and assertions; its draft definitions are
replaced by the migration. Everything runs inside one transaction that rolls back, so
nothing is left on the linked project. Usage: y01-migration-suite.py [fixture ...]
"""
import pathlib
import re
import subprocess
import sys
import tempfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from y01_migration_source import ROOT, migration_text  # noqa: E402

FIXTURES = '''
y01-y02-checklist-test.sql
y01-y02-label-assignment-test.sql
y01-y02-label-create-assign-test.sql
y01-y02-links-test.sql
y01-y02-recurrence-toggle-test.sql
y01-y02-recurring-instance-test.sql
y02-card-create-project-archive-test.sql
y02-card-move-test.sql
y02-card-text-integration-test.sql
y02-column-comment-create-test.sql
y02-column-delete-max-test.sql
y02-column-delete-test.sql
y02-combined-flow-test.sql
y02-inbox-move-test.sql
y02-max-group-test.sql
y02-project-column-fields-test.sql
y02-project-create-test.sql
y02-project-delete-test.sql
y02-status-deadline-test.sql
y02-text-delete-integration-test.sql
y02-transaction-test.sql
y01-migration-test.sql
'''.split()

# These fixtures arrange state with direct UPDATEs while acting as `authenticated`. The
# migration revokes such writes from clients; the grant below exists only inside the
# rolled-back test transaction and is not needed by the security-definer handlers.
ARRANGE_GRANTS = {
    'y02-card-create-project-archive-test.sql': 'grant update on public.cards, public.projects to authenticated;',
    'y02-column-comment-create-test.sql': 'grant update on public.cards to authenticated;',
    'y02-project-column-fields-test.sql': 'grant update on public.projects to authenticated;',
    'y02-project-delete-test.sql': 'grant update on public.projects to authenticated;',
}


def compose(name):
    sql = (ROOT / 'docs' / name).read_text()
    if not re.search(r'(?im)^\s*begin\s*;', sql) or not re.search(r'(?im)^\s*rollback\s*;', sql):
        raise RuntimeError(f'{name} must run inside a transaction that rolls back')
    start = sql.index('\ninsert into auth.users')
    header = []
    for line in sql[:start].splitlines():
        if re.match(r'\s*(begin\s*;|set local\b)', line, re.I):
            header.append(line)
        elif line.strip():
            break
    header = '\n'.join(header)
    return f'{header}\n{migration_text()}\n{ARRANGE_GRANTS.get(name, "")}\n{sql[start:]}'


def run(name):
    sql = compose(name)
    marker = re.search(r"(?i)select\s+'([A-Z0-9_]+_OK)'\s+as\s+result", sql).group(1)
    with tempfile.NamedTemporaryFile('w', suffix='.sql', delete=False) as f:
        f.write(sql)
        path = f.name
    try:
        result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', path, '--output', 'json'],
                                cwd=ROOT, text=True, capture_output=True, timeout=180)
    finally:
        pathlib.Path(path).unlink(missing_ok=True)
    if result.returncode or marker not in result.stdout:
        raise RuntimeError(f'{name} failed\n{result.stderr[-2500:]}\n{result.stdout[-2500:]}')
    print(marker, flush=True)


if __name__ == '__main__':
    names = sys.argv[1:] or FIXTURES
    failed = []
    for fixture in names:
        try:
            run(fixture)
        except RuntimeError as error:
            failed.append(fixture)
            print(error, flush=True)
    if failed:
        raise SystemExit(f'Y01_MIGRATION_SUITE_FAILED: {failed}')
    print(f'Y01_MIGRATION_SUITE_OK: {len(names)}')

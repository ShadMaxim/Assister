#!/usr/bin/env python3
"""Run the Y01/Y02 SQL fixtures sequentially; every fixture rolls back its changes."""
import pathlib
import re
import subprocess

root = pathlib.Path(__file__).resolve().parents[1]
tests = '''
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
'''.split()
for name in tests:
    path = root / 'docs' / name
    sql = path.read_text()
    if not re.search(r'(?im)^\s*begin\s*;', sql) or not re.search(r'(?im)^\s*rollback\s*;', sql):
        raise RuntimeError(f'{name} must run inside a transaction that rolls back')
    marker = re.search(r"(?i)select\s+'([A-Z0-9_]+_OK)'\s+as\s+result", sql)
    if not marker:
        raise RuntimeError(f'{name} has no result marker')
    result = subprocess.run(['supabase', 'db', 'query', '--remote', '--yes', '--file', str(path), '--output', 'json'],
                            cwd=root, text=True, capture_output=True, timeout=90)
    if result.returncode or marker.group(1) not in result.stdout:
        raise RuntimeError(f'{name} failed\n{result.stderr[-1800:]}\n{result.stdout[-1800:]}')
    print(marker.group(1), flush=True)
print(f'Y02_REGRESSION_SUITE_OK: {len(tests)}')

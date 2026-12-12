#!/usr/bin/env python3
"""Run the Python probes of Y01/Y02 against the Y01 migration instead of the drafts.

Each probe's SQL source (the drafts it concatenated) is swapped for the migration:
committed two-connection probes get only its assister_private objects inside their own
temporary schema, rollback-only probes get the whole migration. Probes keep their own
setup, assertions and cleanup. Usage: y01-migration-probe-suite.py [probe ...]
"""
import pathlib
import re
import runpy
import sys
import tempfile

DOCS = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(DOCS))
from y01_migration_source import migration_text, private_source  # noqa: E402

# Committed probes in an isolated schema: source = private_source(schema).
ISOLATED = '''
y01-lock-concurrency-test.py
y01-delete-edit-concurrency-test.py
y01-edit-delete-concurrency-test.py
y01-move-delete-concurrency-test.py
y01-move-archive-concurrency-test.py
y01-project-delete-restore-concurrency-test.py
y01-column-delete-create-concurrency-test.py
y01-y02-recurring-concurrency-test.py
y01-y02-return-archived-concurrency-test.py
y02-card-text-concurrency-test.py
y02-column-edit-concurrency-test.py
y02-edit-delete-concurrency-test.py
y02-h02-card-concurrency-test.py
y02-h02-workspace-concurrency-test.py
y02-concurrency-test.py
y02-payload-limits-test.py
'''.split()

# Rollback-only probes: source = whole migration (+ extra test-only drafts).
WHOLE = {
    'y01-y02-return-archived-card-test.py': '',
    'y02-h02-workspace-test.py': '',
    'y02-write-hardening-test.py': '',
}

ASSIGNMENT = re.compile(r'^(\s*)(source|delete_source)\s*(\+?=)')


def patched(name):
    lines = (DOCS / name).read_text().splitlines(keepends=True)
    start = next(i for i, line in enumerate(lines) if re.match(r'^\s*source\s*=', line))
    end = start
    while end < len(lines) and ASSIGNMENT.match(lines[end]):
        end += 1
    indent = ASSIGNMENT.match(lines[start]).group(1)
    if name in ISOLATED:
        replacement = f'{indent}source = private_source(schema)\n'
    else:
        replacement = f'{indent}source = migration_text() + {WHOLE[name]!r}\n'
    header = 'from y01_migration_source import migration_text, private_source\n'
    return header + ''.join(lines[:start]) + replacement + ''.join(lines[end:])


def run(name):
    code = patched(name)
    # Keep the probe's own location so its `root` still resolves to the repository.
    with tempfile.NamedTemporaryFile('w', suffix='.py', dir=DOCS, prefix='.probe-', delete=False) as f:
        f.write(code)
        path = pathlib.Path(f.name)
    try:
        runpy.run_path(str(path), run_name='__main__')
    finally:
        path.unlink(missing_ok=True)


if __name__ == '__main__':
    names = sys.argv[1:] or ISOLATED + list(WHOLE)
    failed = []
    for probe in names:
        print(f'-- {probe}', flush=True)
        try:
            run(probe)
        except BaseException as error:  # probes raise RuntimeError or SystemExit
            failed.append(probe)
            print(f'{probe} failed: {str(error)[-2500:]}', flush=True)
    if failed:
        raise SystemExit(f'Y01_MIGRATION_PROBES_FAILED: {failed}')
    print(f'Y01_MIGRATION_PROBES_OK: {len(names)}')

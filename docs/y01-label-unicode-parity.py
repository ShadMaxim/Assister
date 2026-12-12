#!/usr/bin/env python3
"""Read-only JVM/Supabase lowercase comparison; requires Java 21 and linked Supabase CLI."""
import json
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
output = subprocess.run(['/usr/bin/java', str(root / 'docs/AssisterUnicodeCorpus.java')], cwd=root, text=True, capture_output=True, check=True, timeout=30).stdout
rows = [line.split() for line in output.splitlines()]
if not rows or any(len(row) != 2 or not all(all(c in '0123456789abcdef' for c in value) for value in row) for row in rows):
    raise RuntimeError('Invalid generated corpus')
values = ','.join("(convert_from(decode('%s','hex'),'UTF8'),convert_from(decode('%s','hex'),'UTF8'))" % tuple(row) for row in rows)
sql = ('with corpus(input,expected) as (values ' + values + ') '
       'select count(*) as tested, count(*) filter (where lower(input collate "default")<>expected) as mismatches from corpus;')
with tempfile.NamedTemporaryFile(mode='w', suffix='.sql', delete=False) as f:
    f.write(sql)
    path = Path(f.name)
try:
    result = subprocess.run(['supabase','db','query','--remote','--read-only','--file',str(path),'--output','json'], cwd=root, text=True, capture_output=True, check=True, timeout=60)
    row = json.loads(result.stdout)['rows'][0]
    print('JVM_CASE_MAPPING_TESTED:', row['tested'])
    print('JVM_CASE_MAPPING_MISMATCHES:', row['mismatches'])
    if row['mismatches'] != 0:
        raise SystemExit(1)
finally:
    path.unlink(missing_ok=True)

"""Y01 migration text for tests: the whole migration or only its assister_private objects.

Tests built on the earlier drafts call these helpers instead of concatenating the
drafts, so the deployed migration itself is what they exercise.
"""
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[1]
MIGRATION = ROOT / 'supabase/migrations/20261212200000_y01_operations.sql'


def migration_text():
    return MIGRATION.read_text()


def statements(text):
    """Split SQL into statements, keeping dollar-quoted bodies, strings and comments intact."""
    out, start, i, n = [], 0, 0, len(text)
    while i < n:
        if text.startswith('--', i):
            j = text.find('\n', i)
            i = n if j < 0 else j + 1
            continue
        m = re.match(r'\$[A-Za-z_]*\$', text[i:i + 64])
        if m:
            tag = m.group(0)
            i = text.index(tag, i + len(tag)) + len(tag)
            continue
        if text[i] == "'":
            j = i + 1
            while True:
                j = text.index("'", j)
                if text.startswith("''", j):
                    j += 2
                    continue
                break
            i = j + 1
            continue
        if text[i] == ';':
            out.append(text[start:i + 1].strip())
            start = i + 1
        i += 1
    tail = text[start:].strip()
    if tail:
        out.append(tail)
    return out


def _code(statement):
    """Statement without leading comment lines."""
    return re.sub(r'^(\s*--[^\n]*\n)+', '', statement).lstrip()


def private_source(schema):
    """Only assister_private objects, renamed into an isolated schema for committed concurrency probes.

    Public wrappers, changes to public tables and the privilege hardening are left out, so
    a probe never touches shared objects.
    """
    kept = []
    for st in statements(migration_text()):
        code = _code(st).lower()
        if code.startswith('do $$'):
            continue
        if re.match(r'(create|alter|revoke|grant)\b', code) and 'public.' in code.split('$$')[0] \
                and 'assister_private.' not in code.split('$$')[0]:
            continue
        if code.startswith('alter table public.'):
            continue
        if code.startswith('grant usage on schema'):
            continue
        kept.append(st)
    source = '\n'.join(kept).replace('create schema if not exists assister_private;', '')
    source = source.replace('create or replace function assister_private.', 'create function assister_private.')
    return f'create schema {schema};\n' + source.replace('assister_private', schema)

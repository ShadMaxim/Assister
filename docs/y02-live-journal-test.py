#!/usr/bin/env python3
"""Opt-in Y02 live test against the deployed journal (migration 20261212200000_y01_operations).

Signs in two existing test accounts (email and password are typed locally, never stored),
records real operations through the Y01 handlers and runs RevisionJournalLiveTest with the
cursors and IDs. Account A: project with three columns, card created, retitled and deleted.
Account B: its own project. Cleanup archives and deletes both projects through the handlers;
their revisions stay in the test accounts' journal. No service key is used.

Usage: y02-live-journal-test.py            run against Supabase (interactive sign-in)
       y02-live-journal-test.py --self-check  check request building offline
"""
import getpass
import json
import os
import pathlib
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
BASE = 'https://kfypwcxtlcydqnyvdxvk.supabase.co'
KEY = 'sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo'
KOTLIN_TEST = ROOT / 'shared/data/board/src/desktopTest/kotlin/app/assister/data/board/RevisionJournalLiveTest.kt'
REPORT = ROOT / 'shared/data/board/build/test-results/desktopTest/TEST-app.assister.data.board.RevisionJournalLiveTest.xml'
COLUMNS = [('current_week', 'Эта неделя', 'a'), ('next_week', 'Следующая неделя', 'b'), ('later', 'Позже', 'c')]


def request(method, path, body=None, token=None):
    headers = {'apikey': KEY, 'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as response:
            return response.status, json.loads(response.read() or b'null')
    except urllib.error.HTTPError as error:
        try:
            payload = json.loads(error.read(4096))
            code = payload.get('error_code', payload.get('code')) if isinstance(payload, dict) else None
        except (ValueError, UnicodeDecodeError):
            code = None
        safe = code if isinstance(code, str) and re.fullmatch(r'[A-Za-z0-9_]{1,60}', code) else None
        return error.code, {'error_code': safe} if safe else None


def login(label):
    email = input('Email тестового аккаунта ' + label + ': ').strip()
    password = getpass.getpass('Пароль (при вводе не отображается): ')
    status, data = request('POST', '/auth/v1/token?grant_type=password', {'email': email, 'password': password})
    password = None
    if status != 200 or not isinstance(data, dict) or not data.get('access_token'):
        suffix = f" ({data['error_code']})" if isinstance(data, dict) and data.get('error_code') else ''
        raise RuntimeError(f'Вход тестового аккаунта {label} не удался: HTTP {status}{suffix}')
    return str(uuid.UUID(data['user']['id'])), data['access_token']


def local_time_zone():
    target = os.path.realpath('/etc/localtime')
    match = re.search(r'zoneinfo/(.+)$', target)
    return match.group(1) if match else 'UTC'


def workspace_of(token, label):
    status, rows = request('GET', '/rest/v1/workspaces?select=id', token=token)
    if status != 200 or not isinstance(rows, list) or len(rows) > 1:
        raise RuntimeError(f'Не удалось прочитать пространство аккаунта {label}: HTTP {status}')
    if rows:
        return str(uuid.UUID(rows[0]['id']))
    # Same call the app makes after sign-in (H02); it also records the workspace revision.
    zone = local_time_zone()
    status, created = request('POST', '/rest/v1/rpc/ensure_personal_workspace', {'p_time_zone': zone}, token)
    if status != 200 or not isinstance(created, list) or len(created) != 1:
        detail = created.get('error_code') if isinstance(created, dict) else ''
        raise RuntimeError(f'Не удалось создать пространство аккаунта {label}: HTTP {status} {detail}')
    print(f'У аккаунта {label} не было личного пространства; создано с поясом {zone}.', flush=True)
    return str(uuid.UUID(created[0]['workspace_id']))


def journal_head(token):
    cursor = 0
    while True:
        status, rows = request('POST', '/rest/v1/rpc/y02_read_changes', {'p_after': cursor, 'p_limit': 200}, token)
        if status != 200 or not isinstance(rows, list):
            raise RuntimeError(f'Чтение журнала не удалось: HTTP {status}')
        if not rows:
            return cursor
        cursor = rows[-1]['revision']


def project_call(workspace, project, columns, now):
    return 'y01_create_project', {
        'p_workspace': workspace, 'p_operation': str(uuid.uuid4()), 'p_id': project, 'p_name': 'Проверка журнала Y02',
        'p_sort': 'zzzz', 'p_color': 'green', 'p_pinned': False, 'p_created': now,
        'p_columns': [{'id': column, 'title': title, 'kind': kind, 'sort_key': key}
                      for column, (kind, title, key) in zip(columns, COLUMNS)],
    }


def card_calls(workspace, card, column, title, now):
    return [
        ('y01_create_card', {'p_workspace': workspace, 'p_operation': str(uuid.uuid4()), 'p_card': card, 'p_column': column,
                             'p_title': 'Карточка проверки', 'p_sort': 'a', 'p_source': 'manual', 'p_created': now,
                             'p_date': None, 'p_time': None}),
        ('y01_set_card_text', {'p_workspace': workspace, 'p_operation': str(uuid.uuid4()), 'p_card': card,
                               'p_field': 'title', 'p_value': title}),
        ('y01_delete_card', {'p_workspace': workspace, 'p_operation': str(uuid.uuid4()), 'p_card': card}),
    ]


def cleanup_calls(workspace, project, now):
    return [
        ('y01_set_project_archive', {'p_workspace': workspace, 'p_operation': str(uuid.uuid4()), 'p_project': project, 'p_archived_at': now}),
        ('y01_delete_project', {'p_workspace': workspace, 'p_operation': str(uuid.uuid4()), 'p_project': project}),
    ]


def call(token, name, params):
    status, outcome = request('POST', '/rest/v1/rpc/' + name, params, token)
    if status != 200 or outcome != 'accepted':
        detail = outcome.get('error_code') if isinstance(outcome, dict) else outcome
        raise RuntimeError(f'{name}: HTTP {status}, {detail}')


def kotlin_env(values):
    names = re.search(r'val names = listOf\((.*?)\)', KOTLIN_TEST.read_text(), re.S).group(1)
    expected = set(re.findall(r'"([A-Z_]+)"', names))
    if expected != set(values):
        raise RuntimeError(f'Переменные теста не совпадают: {sorted(expected ^ set(values))}')
    return {'ASSISTER_Y02_JOURNAL_' + k: str(v) for k, v in values.items()}


def run_kotlin(values, secrets):
    env = os.environ.copy()
    env.update(kotlin_env(values))
    if sys.platform == 'darwin':
        env['JAVA_HOME'] = subprocess.check_output(['/usr/libexec/java_home', '-v', '21'], text=True).strip()
    result = subprocess.run([str(ROOT / 'gradlew'), ':shared:data:board:desktopTest', '--tests', '*RevisionJournalLiveTest',
                             '--rerun-tasks', '--no-daemon', '--console=plain', '--offline'],
                            cwd=ROOT, env=env, text=True, capture_output=True, timeout=600)
    if result.returncode or 'BUILD SUCCESSFUL' not in result.stdout or not REPORT.exists():
        output = (result.stdout + '\n' + result.stderr)[-3000:]
        for secret in secrets:
            output = output.replace(secret, '[REDACTED]')
        raise RuntimeError('Kotlin-тест не прошёл\n' + output)
    suite = ET.parse(REPORT).getroot()
    if suite.get('tests') != '1' or any(suite.get(k) != '0' for k in ('failures', 'errors', 'skipped')):
        raise RuntimeError('Kotlin-тест не выполнился (пропущен или с ошибкой)')


def main():
    user_a, token_a = login('A')
    user_b, token_b = login('B')
    if user_a == user_b:
        raise RuntimeError('Нужны два разных тестовых аккаунта')
    workspace_a, workspace_b = workspace_of(token_a, 'A'), workspace_of(token_b, 'B')
    tag = uuid.uuid4().hex[:12]
    project_a, project_b = f'y02-live-{tag}-a', f'y02-live-{tag}-b'
    columns_a = [f'{project_a}-{kind}' for kind, _, _ in COLUMNS]
    columns_b = [f'{project_b}-{kind}' for kind, _, _ in COLUMNS]
    card_a, title_a = f'{project_a}-card', 'Переименованная карточка ' + tag
    now = int(time.time() * 1000)
    created = []
    try:
        start_a, start_b = journal_head(token_a), journal_head(token_b)
        call(token_a, *project_call(workspace_a, project_a, columns_a, now))
        created.append((token_a, workspace_a, project_a))
        for name, params in card_calls(workspace_a, card_a, columns_a[0], title_a, now):
            call(token_a, name, params)
        call(token_b, *project_call(workspace_b, project_b, columns_b, now))
        created.append((token_b, workspace_b, project_b))
        print('Операции записаны, запускаю Kotlin-клиент...', flush=True)
        run_kotlin({
            'URL': BASE, 'KEY': KEY,
            'ACCOUNT_A': user_a, 'TOKEN_A': token_a, 'WORKSPACE_A': workspace_a, 'START_A': start_a,
            'PROJECT_A': project_a, 'CARD_A': card_a, 'TITLE_A': title_a,
            'ACCOUNT_B': user_b, 'TOKEN_B': token_b, 'WORKSPACE_B': workspace_b, 'START_B': start_b,
            'PROJECT_B': project_b,
        }, [token_a, token_b])
        print('Y02_LIVE_JOURNAL_OK', flush=True)
    finally:
        failed = []
        for token, workspace, project in created:
            try:
                for name, params in cleanup_calls(workspace, project, int(time.time() * 1000)):
                    call(token, name, params)
            except RuntimeError as error:
                failed.append(f'{project}: {error}')
        if failed:
            print('Очистка не подтверждена: ' + '; '.join(failed), file=sys.stderr, flush=True)
            raise SystemExit(1)
        print('Y02_LIVE_JOURNAL_CLEANUP_OK', flush=True)


def self_check():
    workspace = str(uuid.uuid4())
    columns = ['p-current_week', 'p-next_week', 'p-later']
    name, params = project_call(workspace, 'p', columns, 1)
    assert name == 'y01_create_project' and [c['kind'] for c in params['p_columns']] == ['current_week', 'next_week', 'later']
    calls = [project_call(workspace, 'p', columns, 1), *card_calls(workspace, 'c', columns[0], 'T', 1), *cleanup_calls(workspace, 'p', 2)]
    migration = (ROOT / 'supabase/migrations/20261212200000_y01_operations.sql').read_text()
    for name, params in calls:
        signature = re.search(rf'create function public\.{name}\((.*?)\)\s*returns', migration, re.S).group(1)
        expected = [part.split()[0] for part in signature.split(',')]
        if expected != list(params):
            raise RuntimeError(f'{name}: параметры {list(params)} не совпадают с {expected}')
        json.dumps(params)
    operations = [p['p_operation'] for _, p in calls]
    assert len(set(operations)) == len(operations)
    kotlin_env({k: 'x' for k in ['URL', 'KEY', 'ACCOUNT_A', 'TOKEN_A', 'WORKSPACE_A', 'START_A', 'PROJECT_A', 'CARD_A',
                                 'TITLE_A', 'ACCOUNT_B', 'TOKEN_B', 'WORKSPACE_B', 'START_B', 'PROJECT_B']})
    print('Y02_LIVE_JOURNAL_SELF_CHECK_OK')


if __name__ == '__main__':
    self_check() if sys.argv[1:] == ['--self-check'] else main()

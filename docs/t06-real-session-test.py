import concurrent.futures, getpass, json, urllib.error, urllib.request, uuid
BASE = 'https://kfypwcxtlcydqnyvdxvk.supabase.co'
KEY = 'sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo'
def call(method, path, body=None, token=None):
    headers = {'apikey': KEY, 'Content-Type': 'application/json', 'Prefer': 'return=representation'}
    if token: headers['Authorization'] = 'Bearer ' + token
    data = json.dumps(body).encode() if body is not None else None
    try:
        with urllib.request.urlopen(urllib.request.Request(BASE + path, data=data, headers=headers, method=method), timeout=30) as resp:
            raw = resp.read()
            return resp.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as error:
        return error.code, json.loads(error.read())
def login(label):
    email = input('Email тестового пользователя ' + label + ': ').strip()
    password = getpass.getpass('Пароль: ')
    code, data = call('POST', '/auth/v1/token?grant_type=password', {'email': email, 'password': password})
    if code != 200: raise RuntimeError('Вход не выполнен: HTTP ' + str(code) + ', код: ' + str(data.get('error_code', data.get('code', data.get('error', 'не указан')))))
    return data['access_token'], data['user']['id']
a1, owner = login('A, устройство 1')
a2, owner2 = login('A, устройство 2')
b, other = login('B')
if owner != owner2 or owner == other: raise SystemExit('Нужны две сессии аккаунта A и отдельный аккаунт B')
op = str(uuid.uuid4())
path = '/rest/v1/t06_test_operations?operation_id=eq.' + op
payload = {'p_id': op, 'p_payload': {'type': 'card', 'field': 'title', 'value': 'test'}}
try:
    def send(token): return call('POST', '/rest/v1/rpc/t06_test_accept', payload, token)
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(send, [a1, a2]))
    if sorted(x[1] for x in results if x[0] == 200) != ['accepted', 'duplicate']:
        raise RuntimeError('Параллельная обработка: ' + str(results))
    status, data = call('GET', path + '&select=operation_id,payload', token=a2)
    if status != 200 or len(data) != 1: raise RuntimeError('Второе устройство не получило запись')
    status, data = call('GET', path + '&select=operation_id', token=b)
    if status != 200 or data != []: raise RuntimeError('Изоляция чтения не прошла')
    altered = {'p_id': op, 'p_payload': {'type': 'card', 'field': 'title', 'value': 'different'}}
    status, data = call('POST', '/rest/v1/rpc/t06_test_accept', altered, a1)
    if status != 200 or data != 'conflict': raise RuntimeError('Изменённый payload не отклонён')
    status, data = call('POST', '/rest/v1/t06_test_operations', {'owner_id': owner, 'operation_id': str(uuid.uuid4()), 'payload': {}}, b)
    if status not in (401, 403): raise RuntimeError('Подмена владельца не отклонена: HTTP ' + str(status))
    status, data = call('DELETE', path, token=b)
    if status != 200 or data != []: raise RuntimeError('Чужую запись удалось удалить')
    print('T06_REAL_SESSION_OK: две сессии, параллельный повтор, конфликт и изоляция')
finally:
    status, data = call('DELETE', path, token=a1)
    print('Очистка тестовой операции:', 'успешна' if status == 200 and isinstance(data, list) and len(data) <= 1 else 'не выполнена; ID ' + op)

import concurrent.futures, getpass, json, os, urllib.error, urllib.request, uuid
BASE='https://kfypwcxtlcydqnyvdxvk.supabase.co'
KEY='sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo'
def call(method,path,body=None,token=None):
    headers={'apikey':KEY,'Content-Type':'application/json','Prefer':'return=representation'}
    if token: headers['Authorization']='Bearer '+token
    data=json.dumps(body).encode() if body is not None else None
    try:
        with urllib.request.urlopen(urllib.request.Request(BASE+path,data=data,headers=headers,method=method),timeout=30) as r:
            raw=r.read(); return r.status,json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        return e.code,json.loads(e.read())
def login(label):
    email=input('Email тестового пользователя '+label+': ').strip(); password=getpass.getpass('Пароль: ')
    status,data=call('POST','/auth/v1/token?grant_type=password',{'email':email,'password':password})
    if status!=200:
        code=data.get('error_code', data.get('code', data.get('error', 'unknown')))
        raise RuntimeError('Ошибка входа HTTP '+str(status)+', код: '+str(code))
    return data['access_token'],data['user']['id']
a,owner=login('A'); b,other=login('B')
if owner==other: raise SystemExit('Нужны два разных тестовых аккаунта')
status, rows=call('GET','/rest/v1/workspaces?select=id',token=a)
if status!=200: raise RuntimeError('Невозможно прочитать пространство A: HTTP '+str(status))
if rows: space=rows[0]['id']; created=False
else:
    status,data=call('POST','/rest/v1/rpc/ensure_personal_workspace',{'p_time_zone':'Europe/Minsk'},a)
    if status!=200 or len(data)!=1: raise RuntimeError('Невозможно создать тестовое пространство: '+str(status))
    space=data[0]['workspace_id']; created=True
card='y01-test-'+str(uuid.uuid4()); op=str(uuid.uuid4()); inserted=False
try:
    payload={'workspace_id':space,'owner_id':owner,'id':card,'title':'before','description':'','sort_key':'a','is_done':False,'carry_count':0,'created_at':0,'updated_at':0}
    status,data=call('POST','/rest/v1/cards',payload,a)
    if status!=201: raise RuntimeError('Создание тестовой карточки: '+str(status)+' '+str(data))
    inserted=True
    request={'p_workspace':space,'p_operation':op,'p_card':card,'p_title':'after'}
    def send(_): return call('POST','/rest/v1/rpc/y01_set_card_title',request,a)
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool: results=list(pool.map(send,range(2)))
    if any(status!=200 or result!='accepted' for status,result in results): raise RuntimeError('Параллельный повтор: '+str(results))
    altered=dict(request,p_title='different')
    status,result=call('POST','/rest/v1/rpc/y01_set_card_title',altered,a)
    if status!=200 or result!='conflict': raise RuntimeError('Конфликт не отклонён: '+str(status)+' '+str(result))
    status,result=call('POST','/rest/v1/rpc/y01_set_card_title',dict(request,p_operation=str(uuid.uuid4())),b)
    if status not in (401,403): raise RuntimeError('Чужой аккаунт не отклонён: '+str(status)+' '+str(result))
    status,result=call('GET','/rest/v1/cards?workspace_id=eq.'+space+'&id=eq.'+card+'&select=title',token=a)
    if status!=200 or result!=[{'title':'after'}]: raise RuntimeError('Неверный результат карточки: '+str(status))
    print('Y01_PARALLEL_API_OK')
finally:
    if inserted:
        status,deleted=call('DELETE','/rest/v1/cards?workspace_id=eq.'+space+'&id=eq.'+card,token=a)
        print('Очистка карточки:', 'успешна' if status==200 and len(deleted)==1 else 'ОШИБКА: '+card)
    if created:
        print('Тестовое пространство оставлено без удаления; ID:', space)

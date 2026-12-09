import concurrent.futures, getpass, json, urllib.request, urllib.error
URL='https://kfypwcxtlcydqnyvdxvk.supabase.co'
KEY='sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo'
def req(method,path,body=None,token=None):
 h={'apikey':KEY,'Content-Type':'application/json','Prefer':'return=representation'}
 if token: h['Authorization']='Bearer '+token
 try:
  with urllib.request.urlopen(urllib.request.Request(URL+path,data=json.dumps(body).encode() if body is not None else None,headers=h,method=method),timeout=30) as r:
   data=r.read(); return r.status, json.loads(data) if data else None
 except urllib.error.HTTPError as e: return e.code,json.loads(e.read())
def login(n):
 email=input('Email тестового пользователя %s: '%n).strip(); pwd=getpass.getpass('Пароль: ')
 status,data=req('POST','/auth/v1/token?grant_type=password',{'email':email,'password':pwd})
 if status!=200: raise RuntimeError('Не удалось войти: HTTP %s'%status)
 return data['access_token'],data['user']['id']
a,aid=login(1); b,bid=login(2)
if aid==bid: raise SystemExit('Нужны два разных пользователя')
status,existing=req('GET','/rest/v1/workspaces?select=id',token=a)
if status!=200 or existing!=[]: raise SystemExit('Для безопасности нужен первый тестовый пользователь без пространства; проверка остановлена')
workspace=None
try:
 def ensure(zone): return req('POST','/rest/v1/rpc/ensure_personal_workspace',{'p_time_zone':zone},a)
 with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
  futures=[pool.submit(ensure,z) for z in ('Europe/Minsk','Europe/Berlin')]
  results=[f.result() for f in futures]
 for status,data in results:
  if status!=200 or len(data)!=1: raise RuntimeError('Ошибка вызова RPC: HTTP %s; %s'%(status,data))
 rows=[data[0] for _,data in results]; workspace=rows[0]['workspace_id']
 if rows[1]!=rows[0]: raise RuntimeError('Параллельные запросы вернули разные результаты')
 status,again=ensure('Asia/Tokyo')
 if status!=200 or again!=[rows[0]]: raise RuntimeError('Повтор изменил ID или пояс')
 status,other=req('GET','/rest/v1/workspaces?id=eq.'+workspace+'&select=id',token=b)
 if status!=200 or other!=[]: raise RuntimeError('Изоляция пользователей не подтверждена')
 print('H02_API_OK: параллельные запросы и повтор вернули один ID и один пояс; чужое пространство недоступно')
finally:
 # The pre-check verified that this user had no workspace before this test.
 status,rows=req('GET','/rest/v1/workspaces?select=id',token=a)
 if status==200 and len(rows)==1:
  wid=rows[0]['id']; status,deleted=req('DELETE','/rest/v1/workspaces?id=eq.'+wid,token=a)
  print('Очистка:', 'успешна' if status==200 and len(deleted)==1 else 'не выполнена; проверьте тестового пользователя')
 elif status==200 and rows==[]: print('Очистка: тестовое пространство отсутствует')
 else: print('Очистка: не выполнена; проверьте тестового пользователя')

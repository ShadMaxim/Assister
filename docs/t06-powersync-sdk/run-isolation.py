import getpass, json, os, subprocess, urllib.error, urllib.request
from pathlib import Path
base='https://kfypwcxtlcydqnyvdxvk.supabase.co'
key='sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo'
def login(label):
    email=input('Email тестового пользователя '+label+': ').strip()
    password=getpass.getpass('Пароль: ')
    request=urllib.request.Request(base+'/auth/v1/token?grant_type=password', data=json.dumps({'email':email,'password':password}).encode(), headers={'apikey':key,'Content-Type':'application/json'},method='POST')
    try:
        with urllib.request.urlopen(request,timeout=30) as response: return json.load(response)
    except urllib.error.HTTPError as error:
        print('Вход не выполнен: HTTP',error.code)
        raise SystemExit(1)
a=login('A'); b=login('B')
if a['user']['id']==b['user']['id']: raise SystemExit('Нужны два разных аккаунта')
env=os.environ.copy()
env.update(ASSISTER_T06_TOKEN=a['access_token'],ASSISTER_T06_USER=a['user']['id'],ASSISTER_T06_TOKEN_B=b['access_token'],ASSISTER_T06_USER_B=b['user']['id'])
env['JAVA_HOME']=subprocess.check_output(['/usr/libexec/java_home','-v','21'],text=True).strip()
root=Path(__file__).resolve().parents[2]
subprocess.run([str(root/'gradlew'),'-p',str(Path(__file__).resolve().parent),'verifyIsolation','--console=plain','--offline'],env=env,check=True)

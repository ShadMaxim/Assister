if(location.hash==='#canvas') document.body.classList.add('canvas');
(()=>{
const root=document.getElementById('ritm-screens'),el=root.querySelector('.ritm'),menu=root.querySelector('select')
const names=['Ritm','Студия','Дом','Входящие'],dots=['#9781ed','#42b7bc','#ef9952','#8792a2']
const paths={week:'M4 5H20V21H4Z M8 3V7 M16 3V7 M4 10H20 M8 15L11 18L16 13',folder:'M3 6Q3 4 5 4H10L13 7H20Q22 7 22 9V18Q22 20 20 20H4Q2 20 2 18V6Z',inbox:'M2 14L6 5H18L22 14V20H2Z M2 14H8L10 17H14L16 14H22',plus:'M4 12H20M12 4V20',check:'M5 12L10 17L20 7',down:'M6 9L12 15L18 9',right:'M9 6L15 12L9 18',clock:'M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12M12 7V12L16 14'}
const icon=(k,n=20)=>`<svg width="${n}" height="${n}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${paths[k]}"/></svg>`
const status=`<div class="status">9:41<svg width="66" height="14" viewBox="0 0 66 14" fill="currentColor"><path d="M0 12V9H3V12ZM4 12V7H7V12ZM8 12V4H11V12ZM12 12V1H15V12Z"/><path d="M20 5Q28 -2 36 5M23 8Q28 3 33 8M26 11Q28 9 30 11" fill="none" stroke="currentColor" stroke-width="2.3"/><rect x="41" y="1.5" width="22" height="11" rx="3" fill="none" stroke="currentColor" opacity=".55"/><rect x="43" y="3.5" width="18" height="7" rx="1.5"/><path d="M65 5V9" stroke="currentColor" stroke-width="2"/></svg></div>`
const safe=t=>t.replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;')
const tasks=[[0,'Проверить авторизацию','Вчера, 18:00'],[0,'Обновить экран поиска','Сегодня, 14:30  ·  Чек-лист 2/4'],[0,'Собрать тестовую версию','Пт, 18 дек  ·  Переносов 2'],[1,'Согласовать обложку','Сегодня, 17:00'],[1,'Отправить макеты','Пт, 18 дек'],[2,'Оплатить интернет','Вс, 20 дек'],[0,'Сверить цвета','',true],[0,'Подготовить иконку','',true],[1,'Собрать референсы','',true],[2,'Заказать фильтр','',true],[3,'Выбрать даты отпуска','']]
const btn=(a,t,c='',label='')=>`<button type="button" class="${c} cursor-interaction" data-act="${a}" ${label?'aria-label="'+label+'"':''}>${t}</button>`
const dot=p=>`<span class="dot" style="--dot:${dots[p]}"></span>`
const count=g=>g.filter(t=>t[3]).length
const progress=g=>count(g)+' из '+g.length
const row=t=>{
const id=tasks.indexOf(t)
return `<div class="task">${btn('tick'+id,`<span>${t[3]?icon('check',16):''}</span>`,'tick '+(t[3]?'checked':''),t[3]?'Вернуть в работу':'Завершить')}${btn('open'+id,`<div style="font-size:15px">${safe(t[1])}</div>${t[2]?`<div class="meta flex ${id===0&&!t[3]?'late':''}">${icon('clock',13)}${t[2]}</div>`:''}`,'grow body')}</div>`
}
const rows=g=>'<div class="rows">'+g.map(row).join('')+'</div>'
Object.assign(paths,{search:'M17 10a7 7 0 1 1-14 0a7 7 0 1 1 14 0M15 15l6 6',gear:'M12 3a9 9 0 1 0 .01 0M12 8a4 4 0 1 0 .01 0M12 1v3M12 20v3M1 12h3M20 12h3M4 4l2 2M18 18l2 2M4 20l2-2M18 6l2-2',mic:'M9 5a3 3 0 0 1 6 0v7a3 3 0 0 1-6 0ZM5 11a7 7 0 0 0 14 0M12 18v4',archive:'M3 4H21V8H3ZM5 8V20H19V8M10 12H14',pulse:'M2 12H6L10 3L14 21L18 12H22',back:'M15 5L8 12L15 19'})
tasks.push([3,'Посмотреть доклад про Compose','Голосовая заметка'],[3,'Заказать кабель USB-C','Вчера'],[0,'Подготовить релиз','',false,1],[0,'Авторизация на Windows','',false,2],[0,'Добавить виджет','',false,2])
const titles=['Доска проекта','Карточка задачи','Проекты','Входящие','Быстро добавить','Поиск','Голосовая команда','Итоги недели','Архив недель','Настройки','Вход','Моя неделя','Новый проект','Архив проектов']
const cols=['Текущая','Следующая','Позже'],checks=['Подсветка совпадений','Пустое состояние','Поиск по архиву','Проверка на iPhone'],checked=[true,true,false,false],settings=[true,true,false]
const archived=[['Подготовить прототип','Авторизация через Google','Обновить иконки'],['Проверить сборку','Собрать отзывы']]
let page=0,project=0,col=0,task=1,done=false,history=[],query='автор',scope=0,week=0,voice=0,theme=0,move=0,choice=0,draft='Купить батарейки для мыши',deadline=1,plan=0,values=['Без срока','Завтра, 18 дек','Вс, 20 дек'],archiveProject='Сайт',color=0
const projects=()=>names.map((_,i)=>i).filter(i=>i!==3)
const group=(p,c=0)=>tasks.filter(t=>t[0]===p&&(t[4]||0)===c)
const box=s=>'<div class="rows">'+s+'</div>',label=s=>'<div class="label">'+s+'</div>',sub=s=>'<div class="meta">'+s+'</div>',big=s=>'<div class="lead">'+s+'</div>',flex=s=>'<div class="flex">'+s+'</div>',grow=s=>'<div class="grow">'+s+'</div>',cta=(a,l)=>btn(a,l,'cta'),link=(a,l)=>btn(a,l,'link'),round=(a,k,l)=>btn(a,icon(k),'round',l)
const cell=(a,l,r='',k='')=>{let s=k+grow(l)+'<span class="muted">'+r+'</span>'+(a?icon('right',15):'');return a?btn(a,s,'cell'):'<div class="cell">'+s+'</div>'}
const seg=(l,s,a)=>'<div class="seg">'+l.map((n,i)=>btn(a+i,n,i===s?'sel':'')).join('')+'</div>'
const track=(n,total)=>`<div class="track"><div style="width:${total?n/total*100:0}%"></div></div>`
const head=(l,tools='',back='')=>(back?link('back',icon('back',17)+back):'')+flex(grow('<div class="title">'+l+'</div>')+tools)
const search=round('go5','search','Поиск'),gear=round('go9','gear','Настройки')
const ring=g=>`<div class="ring" style="--pct:${count(g)/Math.max(g.length,1)*100}%"><b>${Math.round(count(g)/Math.max(g.length,1)*100)}%</b></div>`
const doneList=g=>count(g)?btn('done',icon(done?'down':'right',16)+'Выполнено · '+count(g),'flex done')+(done?rows(g.filter(t=>t[3])):''):''
const list=g=>g.some(t=>!t[3])?rows(g.filter(t=>!t[3])):'<div class="empty">Нет открытых задач</div>'
const select=(key,l,options,i)=>`<label class="cell">${grow(l)}<select class="cursor-interaction" data-key="${key}">${options.map((n,j)=>`<option value="${j}" ${j===i?'selected':''}>${n}</option>`).join('')}</select>${icon('down',14)}</label>`
const field=(id,value,hint)=>`<input class="field" id="r-${id}" aria-label="${hint}" placeholder="${hint}" maxlength="80" value="${safe(value).replaceAll('"','&quot;')}">`
const board=()=>{
const g=group(project,col)
return link('go2',icon('back',18)+'Проекты')+flex(grow(flex(dot(project)+'<div class="title">'+names[project]+'</div>')+sub(['14–20 декабря','21–27 декабря','Без привязки к неделе'][col]))+search+round('go8','archive','Архив недель'))+seg(cols,col,'col')+'<div class="block">'+flex(grow('<b>'+progress(g)+' выполнено</b>')+icon('check'))+track(count(g),g.length)+'</div>'+label('В работе · '+(g.length-count(g)))+list(g)+doneList(g)+link('go4',icon('plus')+'Добавить задачу')+link('go20','Колонки проекта')
}
function results(){
const match=s=>s.toLowerCase().includes(query.trim().toLowerCase())
const hits=tasks.filter(t=>t[0]>=0&&match(t[1])),past=archived.flat().filter(match),ps=projects().filter(i=>match(names[i]))
return (ps.length?label('Проекты')+box(ps.map(i=>cell('proj'+i,names[i],'',dot(i))).join('')):'')+label('Карточки · '+hits.length)+box(hits.map(t=>cell('open'+tasks.indexOf(t),safe(t[1])+sub(names[t[0]]+(t[0]===3?'':' · '+cols[t[4]||0])),'',dot(t[0]))).join(''))+(past.length&&scope?label('Архив')+box(past.map(s=>cell('past'+archived.findIndex(g=>g.includes(s)),s,'Ritm')).join('')):'')+(!hits.length&&!ps.length&&!(scope&&past.length)?sub('Совпадений нет'):'')
}
const extra = [
    ['I-Welcome','Первый запуск'], ['IosNav','Нижняя навигация'],
    ['I-Context','Действия с задачей'], ['I-Delete','Удаление задачи'],
    ['I-Edit','Редактор задачи'], ['I-Deadline','Выбор срока'],
    ['I-Columns','Колонки проекта'], ['I-Undo','Отмена действия'],
    ['I-Empty','Пустая неделя'], ['I-Loading','Загрузка'],
    ['I-Offline','Нет сети'], ['I-Error','Ошибка обмена'],
    ['I-Conflict','Конфликт изменений'], ['I-Register','Регистрация'],
    ['I-Recovery','Восстановление пароля'], ['I-Logout','Выход из аккаунта'],
    ['I-Microphone','Доступ к микрофону'], ['I-Speech','Распознавание речи'],
    ['I-Notifications','Уведомления'], ['I-Denied','Доступ запрещён'],
    ['I-Recording','Запись команды'], ['I-NetworkSpeech','Распознавание в сети'],
    ['I-AccountDelete','Удаление аккаунта'], ['I-Move','Перемещение задачи'],
    ['I-NoResults','Нет результатов'], ['I-Import','Перенос проектов']
]
titles.push(...extra.map(x=>x[1]))
let day=18,withTime=true,editTitle='',editNote='',editedNote='',zone=0
const backLink=()=>link('back',icon('back',18)+'Назад')
const panel=html=>'<div class="block">'+html+'</div>'
const center=html=>'<div class="center">'+html+'</div>'
const intro=(k,title,detail)=>center(`<div class="heroIcon">${icon(k,38)}</div>${big(title)}<div class="detail">${detail}</div>`)
const sheet=html=>`<div class="shade"><div class="sheet"><div class="handle"></div>${html}</div></div>`
const danger=(a,text)=>btn(a,text,'danger')
const alertBox=(title,body,no,yes,action,red=false)=>`<div class="shade modal"><div class="notice"><b>${title}</b><p>${body}</p><div>${btn('back',no,'answer')}${btn(action,yes,red?'answer late':'answer')}</div></div></div>`
const authFields=()=>box(cell('','demo@example.com')+cell('','••••••••••')+cell('','••••••••••'))
function additional(n) {
    const title = safe(tasks[1][1])
    const current = group(0).filter(t=>!t[3])
    const preview = head('Ritm',search)+seg(cols,0,'col')+list(current)
    const overview = head('Моя неделя',search)+sub('14–20 декабря')+label('Ritm')+list(current)+label('Студия')+list(group(1).filter(t=>!t[3]))
    switch(n){
    case 14:
        return '<div class="welcome">'+intro('pulse','Добро пожаловать<br>в Ritm','Планируйте неделю по проектам. В понедельник готовые задачи уйдут в архив, а открытые останутся с вами.')+
            box(cell('zone','Часовой пояс',['Europe/Minsk','Europe/Warsaw','UTC'][zone],icon('clock'))+
                cell('','Начало недели','Пн, 00:00',icon('week')))+
            '<div class="detail">Можно начать на этом iPhone и подключить синхронизацию позже.</div>'+
            cta('go22','Начать без аккаунта')+center(link('go10','Войти')+link('go27','Создать аккаунт'))+'</div>'
    case 15: return overview
    case 16: return preview+sheet(big(title)+label('Действия')+box(
        cell('go18','Изменить задачу')+cell('go19','Выбрать срок','',icon('clock'))+
        cell('go37','Переместить','',icon('folder'))+cell('go17','<span class="late">Удалить задачу</span>'))+center(link('back','Отмена')))
    case 17: return preview+alertBox('Удалить задачу?', '«'+title+'» исчезнет с доски и не попадёт в архив. Это действие нельзя отменить.','Отмена','Удалить','remove',true)
    case 18: return flex(link('back','Отмена')+grow('')+link('save','Готово'))+big('Изменить задачу')+
        label('Название')+field('edit',editTitle||tasks[1][1],'Название')+label('Описание')+
        `<textarea aria-label="Описание" maxlength="400">${safe(editNote||editedNote||'Показывать совпадения в названиях проектов и карточек. Архив подключать по запросу.')}</textarea>`+
        label('Параметры')+box(cell('go19','Срок',tasks[1][2].split('  ·')[0],icon('clock'))+cell('go37','Переместить',names[tasks[1][0]],icon('folder')))+
        label('Метки')+panel('<span class="tag">UI</span> <span class="tag">Поиск</span>')+danger('go17','Удалить задачу')
    case 19: return preview+sheet(flex(link('back','Отмена')+grow('')+link('date','Готово'))+
        big('Декабрь 2026')+'<div class="calendar">'+['Пн','Вт','Ср','Чт','Пт','Сб','Вс',''].map(x=>'<small>'+x+'</small>').join('')+
        Array.from({length:31},(_,i)=>btn('day'+(i+1),String(i+1),day===i+1?'picked':'')).join('')+'</div>'+
        box(btn('time',grow('Указать время')+'<span class="switch '+(withTime?'yes':'')+'"></span>','cell')+(withTime?'<label class="cell">Время<input type="time" aria-label="Время" value="'+selectedTime+'"></label>':''))+
        sub('Часовой пояс аккаунта · Europe/Minsk')+danger('clear','Убрать срок'))
    case 20: return head('Колонки','','Ritm')+label('Доска проекта')+box(['Текущая неделя','Следующая неделя','На проверке','Позже'].map((l,i)=>cell('go37',l,[5,1,2,2][i],dot(i))).join(''))+label('На проверке')+panel('Сверить строки интерфейса')+sub('Пользовательские колонки сохраняют задачи при смене недели.')
    case 21: return head('Моя неделя','','Назад')+sub('14–20 декабря')+label('Ritm')+list(current.filter(t=>t!==tasks[1]))+label('Студия')+list(group(1).filter(t=>!t[3]))+'<div class="toast">'+grow('Задача выполнена')+link('undo','Отменить')+'</div>'
    case 22: return head('Моя неделя')+sub('14–20 декабря')+'<div class="welcome">'+intro('week','Неделя свободна','Создайте проект для первых задач или запишите идею во входящие.')+cta('go12','Создать проект')+center(link('go4','Записать во входящие'))+'</div>'
    case 23: return head('Проекты','','Назад')+label('Загружаем проекты…')+box([1,2,3].map(()=>'<div class="skeleton"></div>').join(''))
    case 24: return head('Моя неделя','','Назад')+sub('14–20 декабря')+label('Нет сети')+panel('Две правки сохранены на iPhone.'+sub('Отправим их после подключения.')+link('go25','Повторить сейчас'))+label('Ritm')+list(current)
    case 25: return backLink()+intro('pulse','Не удалось обновить доску','Сервер не ответил. Обе правки остаются в очереди на этом iPhone.')+cta('retry','Повторить')+center(link('go24','Продолжить офлайн'))
    case 26: return backLink()+intro('folder','Задача удалена','На другом устройстве удалили «Обновить экран поиска». Ваш текст можно сохранить в новой задаче.')+label('Ваше описание')+panel('Добавить поиск по архиву и подсветку совпадений.')+cta('copy','Создать новую задачу')+center(link('back','Вернуться'))
    case 27: return backLink()+intro('pulse','Создать аккаунт','Подтвердите почту по ссылке из письма, затем войдите с паролем.')+label('Почта, пароль и повтор пароля')+authFields()+sub('Минимум 8 символов')+cta('go10','Создать аккаунт')+center(link('go10','Уже есть аккаунт'))
    case 28: return backLink()+intro('pulse','Сбросить пароль','Запросите письмо и скопируйте ссылку в Ritm, не открывая её.')+box(cell('','demo@example.com'))+center(link('sent','Отправить письмо'))+label('Ссылка из письма')+panel('Вставьте ссылку')+label('Новый пароль и повтор')+box(cell('','••••••••••')+cell('','••••••••••'))+cta('go10','Сохранить пароль')
    case 29: return backLink()+intro('pulse','Выйти из аккаунта?','Две правки ещё не отправлены. После выхода доски аккаунта будут скрыты.')+cta('go24','Синхронизировать')+danger('go14','Выйти без синхронизации')+center(link('back','Отмена'))
    case 30: return preview+alertBox('Разрешить Ritm доступ к микрофону?','Ritm запишет команду, чтобы вы могли добавить задачу голосом.','Не разрешать','Разрешить','go31')
    case 31: return preview+alertBox('Разрешить Ritm распознавать речь?','Ritm преобразует голосовую команду в текст. Перед использованием сети приложение предупредит вас.','Не разрешать','Разрешить','go34')
    case 32: return preview+alertBox('Разрешить Ritm отправлять уведомления?','Ritm напомнит о сроке за 15 минут или в 09:00, если время не указано.','Не разрешать','Разрешить','go9')
    case 33: return backLink()+intro('mic','Микрофон недоступен','Чтобы диктовать задачи, разрешите доступ к микрофону в настройках iPhone для Ritm.')+cta('go4','Ввести текстом')+center(link('back','Закрыть'))
    case 34: return backLink()+intro('mic','Слушаю…','Русский · На устройстве')+'<div class="wave">'+Array.from({length:36},(_,i)=>'<i style="height:'+(8+Math.round(52*Math.abs(Math.sin(i*1.7)*Math.sin(i/11))))+'px"></i>').join('')+'</div>'+center(big('«Отметь выполненной задачу про авторизацию»'))+cta('go6','Завершить запись')+center(link('go4','Ввести текстом'))
    case 35: return backLink()+intro('mic','Нужна сеть','Распознавание на устройстве недоступно. Для этой команды запись может быть отправлена в Apple.')+cta('go6','Продолжить через сеть')+center(link('go4','Ввести текстом'))
    case 36: return backLink()+big('Удалить аккаунт?')+label('Это действие необратимо')+panel('Облачные проекты, карточки и архив будут удалены. Локальный профиль останется на iPhone.')+label('Подтвердите пароль')+box(cell('','••••••••••'))+sub('Подтверждение действует 5 минут.')+danger('go14','Удалить аккаунт и данные')+center(link('back','Отмена'))
    case 37: return preview+sheet(big('Переместить задачу')+sub(title)+label('Куда')+box(select('move','Проект',projects().map(i=>names[i]),move)+select('plan','Колонка',cols,plan))+cta('relocate','Переместить')+center(link('back','Отмена')))
    case 38: return head('Поиск','','Назад')+panel('Расписание поездов')+intro('search','Ничего не найдено','Измените запрос или включите поиск по архиву.')+cta('go5','Изменить запрос')
    case 39: return backLink()+intro('folder','Перенести проекты?','Данные с этого iPhone появятся в аккаунте demo@example.com только после подтверждения.')+box(projects().map(i=>cell('',names[i],'',dot(i))).join(''))+cta('go11','Перенести в аккаунт')+center(link('go11','Пропустить'))
    }
}
let selectedTime='14:30'

function screen(){
if(page>=14)return additional(page)
const g=tasks.filter(t=>t[0]>=0&&t[0]!==3&&!t[4]),t=tasks[task],inbox=group(3).filter(t=>!t[3]),ck=checked.filter(Boolean).length
switch(page){
case 0:return board()
case 1:return flex(link('back',icon('back',18)+'Назад')+grow('')+(task===1?link('go16','Действия'):''))+flex(dot(t[0])+names[t[0]]+(t[0]===3?'':' · '+cols[t[4]||0]+' неделя').replace('Позже неделя','Позже'))+'<div style="margin:15px 0">'+big(safe(t[1]))+'</div>'+box(cell('tick'+task,t[3]?'Вернуть в работу':'Отметить выполненной','',icon('check'))+cell('','Срок',t[2].split('  ·')[0]||'Без срока',icon('clock',18))+(task===1?cell('','Метки','<span class="tag">UI</span> <span class="tag">Поиск</span>'):''))+(task===1?label('Описание')+panel(safe(editedNote||'Показывать совпадения в названиях проектов и карточек. Архив подключать по запросу.'))+label('Чек-лист · '+ck+' из 4')+box(checks.map((s,i)=>btn('check'+i,`<span class="tick ${checked[i]?'checked':''}" style="width:24px;height:26px"><span>${checked[i]?icon('check',15):''}</span></span>${s}`,'cell')).join(''))+label('Комментарий')+'<div class="block">Сначала показываем активные задачи.</div>':'')
case 2:return head('Проекты',search+gear)+label('Закреплённые')+box(projects().map(p=>{const a=group(p);return cell('proj'+p,'<b>'+names[p]+'</b>'+track(count(a),a.length),progress(a),dot(p))}).slice(0,1).join(''))+label('Остальные')+box(projects().slice(1).map(p=>{const a=group(p);return cell('proj'+p,names[p]+track(count(a),a.length),progress(a),dot(p))}).join('')+cell('go12','Новый проект','',icon('plus')))+label('Обзор')+box(cell('go7','Итоги недели','7–13 дек',icon('week'))+cell('go13','Архив проектов',archiveProject?'1':'0',icon('archive')))+sub('Синхронизировано · только что')
case 3:return head('Входящие',search+round('go30','mic','Голосовая команда'))+sub('Без проекта · '+inbox.length)+(inbox.length?label('Разобрать')+'<div class="block">'+big(safe(inbox[0][1]))+sub(inbox[0][2]||'Сегодня')+select('move','Проект',projects().map(i=>names[i]),move)+select('plan','Колонка',cols,plan)+cta('move','Переместить')+'</div>'+(inbox.length>1?label('Далее')+rows(inbox.slice(1)):''):list([]))+doneList(group(3))
case 4:return board()
case 5:return head('Поиск',round('go6','mic','Голосовая команда'),'Назад')+'<div style="margin-top:15px">'+field('query',query,'Поиск по всем проектам')+'</div>'+seg(['Активные','С архивом'],scope,'scope')+'<div id="r-hits">'+results()+'</div>'
case 6:return link('back',icon('back')+'Назад')+'<div class="center"><div class="heroIcon">'+icon('mic',38)+'</div>'+big('Голосовая команда')+sub('Пример распознавания · Русский')+'<div style="margin:22px 0;font-size:19px">«Отметь выполненной задачу про авторизацию»</div></div>'+label('Какую карточку отметить?')+box([0,14].map((id,i)=>btn('voice'+i,grow(tasks[id][1]+sub('Ritm · '+cols[tasks[id][4]||0]))+(voice===i?icon('check'):''),'cell')).join(''))+cta('confirm','Отметить выполненной')
case 7:return link('back',icon('back')+'Назад')+'<div class="center"><div class="heroIcon">'+icon('check',42)+'</div>'+big('Неделя закрыта')+sub('7–13 декабря · Неделя 50')+'</div>'+label('Итоги')+box(cell('','В архив','7',icon('archive'))+cell('','Перенесено','3',icon('right'))+cell('','Из плана','2',icon('week')))+label('Выполнено по проектам')+box(['3','2','2'].map((n,i)=>cell('hist'+i,names[i],n,dot(i))).join(''))+cta('go11','Открыть текущую неделю')
case 8:{const a=project===0?archived[week]:project===1?[['Согласовать палитру','Сдать иллюстрации'],['Заказать печать']][week]:[['Купить лампу','Оплатить счета'],['Забрать заказ']][week]
return head('Архив недель','','Назад')+sub(names[project]+' · Декабрь')+seg(['7–13 дек','30 ноя – 6 дек'],week,'week')+label('Выполнено · '+a.length)+box(a.map((s,i)=>cell(project===0?'restore'+i:'',s,project===0?'Вернуть':'',icon('check',17))).join(''))+sub('Возвращённые задачи попадут в текущую неделю.')+link('go7','Итоги недели 7–13 декабря')}

case 9:return head('Настройки','','Назад')+label('Аккаунт')+box(cell('go10','Личный профиль'+sub('demo@example.com'),'Вход')+cell('','Синхронизация','Только что'))+label('Оформление')+seg(['Светлое','Тёмное','Системное'],theme,'theme')+label('Задачи')+box(['Напоминания','Звук выполнения','Показывать выполненные'].map((l,i)=>btn('toggle'+i,grow(l)+'<span class="switch '+(settings[i]?'yes':'')+'"></span>','cell')).join(''))+label('Время')+box(cell('','Часовой пояс','Минск, UTC+3')+cell('','Закрытие недели','Пн, 00:00'))+link('go29','Выйти из аккаунта')+danger('go36','Удалить аккаунт')
case 10:return link('back',icon('back')+'Назад')+'<div class="center"><div class="heroIcon">'+icon('pulse',47)+'</div><div class="title">Ritm</div>'+sub('Одна неделя для всех проектов')+'</div>'+label('Вход по почте')+box(cell('','demo@example.com')+cell('','••••••••••'))+cta('go39','Войти')+link('go28','Забыли пароль?')+link('go27','Создать аккаунт')+link('go11','Продолжить без аккаунта')+sub('Демонстрационный профиль')
case 11:return flex(grow('<div class="title">Моя неделя</div>'+sub('14–20 декабря · Готово '+progress(g)))+ring(g))+projects().map(i=>btn('proj'+i,dot(i)+grow(names[i])+'<small>'+progress(group(i))+'</small>'+icon('right',16),'group')+rows(group(i).filter(t=>!t[3]))).join('')+doneList(g)+link('go7','Итоги прошлой недели')
case 12:return head('Новый проект','','Проекты')+label('Название')+field('name','Путешествие','Название проекта')+label('Цвет')+box(flex(['#9781ed','#42b7bc','#ef9952','#ef7fa7','#6d9cff'].map((c,i)=>btn('color'+i,'<span style="display:grid;place-items:center;width:30px;height:30px;border-radius:50%;background:'+c+';color:#16171a">'+(i===color?icon('check'):'')+'</span>','tick','Цвет '+(i+1))).join('')))+label('Колонки')+box(cols.map(c=>cell('',c)).join(''))+cta('create','Создать проект')
case 13:return head('Архив проектов','','Проекты')+label('Скрытые проекты')+(archiveProject?box(cell('unhide',archiveProject,'Восстановить',dot(1))):sub('Архив пуст'))
}}
function render(){
menu.value=page
el.style.colorScheme=['light','dark','inherit'][theme]
const nav=[11,2,3],selected=[11,15,21,22,24].includes(page)?11:page===3?3:2
const dock=[0,2,3,4,11,15,21,22,23,24].includes(page)?'<div class="bar"><div class="dock">'+['Неделя','Проекты','Входящие'].map((l,i)=>btn('go'+nav[i],icon(['week','folder','inbox'][i],21)+l,nav[i]===selected?'active':'')).join('')+'</div>'+round('go4','plus','Быстро добавить').replace('round','plus')+'</div>':''
el.innerHTML=status+'<div class="scroll">'+screen()+'</div>'+dock+'<div class="home"></div>'+(page===4?'<div class="shade"><div class="sheet"><div class="handle"></div>'+flex(link('back','Отмена')+grow('<b class="center" style="display:block">Быстро добавить</b>')+round('go6','mic','Голосовая команда'))+field('draft',draft,'Новая задача')+box(select('choice','Проект',names,choice)+(choice===3?'':select('plan','Колонка',cols,plan))+select('deadline','Срок',values,deadline))+cta('add',choice===3?'Добавить во входящие':'Добавить в проект')+'</div></div>':'')
}
function go(n,direct=false){
if(direct){history=[];project=0;task=1;col=0;choice=0;plan=0;week=0;if(n===4){draft='Купить батарейки для мыши';choice=2;deadline=1}}
else{history.push(page);if(n===4){choice=page===0?project:3;plan=page===0?col:0;draft='';deadline=0}}
page=n;done=settings[2];render()
}
menu.innerHTML=titles.map((l,i)=>`<option value="${i}">${l}</option>`).join('')
menu.onchange=()=>go(+menu.value,true)
root.querySelector('#r-prev').onclick=()=>go((page+titles.length-1)%titles.length,true)
root.querySelector('#r-next').onclick=()=>go((page+1)%titles.length,true)
el.oninput=e=>{
if(e.target.id==='r-edit')editTitle=e.target.value
if(e.target.tagName==='TEXTAREA')editNote=e.target.value
if(e.target.type==='time')selectedTime=e.target.value
if(e.target.id==='r-query'){query=e.target.value;el.querySelector('#r-hits').innerHTML=results()}if(e.target.id==='r-draft')draft=e.target.value}
el.onchange=e=>{const k=e.target.dataset.key,n=+e.target.value;if(!k)return;if(k==='move')move=n;if(k==='choice')choice=n;if(k==='plan')plan=n;if(k==='deadline')deadline=n;render()}
el.onclick=e=>{
const b=e.target.closest('[data-act]');if(!b)return
const [,a,s]=b.dataset.act.match(/^([a-z]+)([0-9]*)$/),i=+s
const y=el.querySelector('.scroll').scrollTop
if(a==='go')return go(i)
if(a==='back'){
    if(page===18){editTitle='';editNote=''}
    if([30,31,32].includes(page)){page=page===32?9:33;return render()}
    const parents={1:0,2:0,4:0,8:0,11:0,16:1,17:16,18:1,19:18,20:0,25:24,26:0,27:14,28:10,29:9,33:4,34:4,35:4,36:9,37:1,38:5,39:10}
    page=history.pop()??parents[page]??2
    render()
    return
}
if(a==='zone')zone=(zone+1)%3
if(a==='day')day=i
if(a==='time')withTime=!withTime
if(a==='date'||a==='clear'){
    const value=a==='clear'?'Без срока':day+' дек'+(withTime?', '+selectedTime:'')
    tasks[1][2]=value+'  ·  Чек-лист '+checked.filter(Boolean).length+'/4'
    page=history.pop()??18
    return render()
}
if(a==='remove'){tasks[1][0]=-1;return go(0,true)}
if(a==='save'){
    tasks[1][1]=editTitle.trim()||tasks[1][1]
    editedNote=editNote||editedNote
    return go(1,true)
}
if(a==='retry'){page=23;render();setTimeout(()=>{if(page===23)go(11)},1100);return}
if(a==='sent'){b.textContent='Письмо отправлено';return}
if(a==='copy'){go(4);draft='Добавить поиск по архиву и подсветку совпадений';choice=0;return render()}
if(a==='relocate'){project=projects()[move];col=plan;tasks[1][0]=project;tasks[1][4]=plan;return go(0)}
if(a==='undo'){tasks[1][3]=false;return go(11)}

if(a==='proj'){project=i;col=0;return go(0)}
if(a==='open'){task=i;return go(1)}
if(a==='hist'||a==='past'){project=a==='hist'?i:0;week=a==='past'?i:0;return go(8)}
if(a==='tick'){tasks[i][3]=!tasks[i][3];if(i===1&&tasks[i][3]&&page===11)return go(21)}
if(a==='check'){checked[i]=!checked[i];tasks[1][2]=tasks[1][2].split('  ·')[0]+'  ·  Чек-лист '+checked.filter(Boolean).length+'/4'}
if(a==='done')done=!done
if(a==='scope')scope=i
if(a==='week')week=i
if(a==='col')col=i
if(a==='theme')theme=i
if(a==='toggle'){settings[i]=!settings[i];if(i===0&&settings[i])return go(32)}
if(a==='voice')voice=i
if(a==='confirm'){task=[0,14][voice];tasks[task][3]=true;return go(1)}
if(a==='move'){const t=group(3).find(t=>!t[3]);t[0]=projects()[move];t[4]=plan;t[2]='';project=t[0];col=plan;return go(0)}
if(a==='restore'){const title=archived[week][i];if(!group(0).some(t=>t[1]===title))tasks.push([0,title,'Из архива']);project=0;col=0;return go(0)}
if(a==='add'){if(!draft.trim())return el.querySelector('input').focus();tasks.push([choice,draft.trim(),deadline?values[deadline]:'',false,choice===3?0:plan]);if(choice===3)return go(3);project=choice;col=plan;return go(0)}
if(a==='color'){const field=el.querySelector('input').value;color=i;render();el.querySelector('input').value=field;return}
if(a==='create'||a==='unhide'){const n=a==='create'?el.querySelector('input').value.trim():archiveProject;if(!n)return;names.push(safe(n));dots.push(a==='create'?['#9781ed','#42b7bc','#ef9952','#ef7fa7','#6d9cff'][color]:dots[1]);if(a==='unhide')archiveProject='';return go(2)}
render();el.querySelector('.scroll').scrollTop=y
}
const width = document.getElementById('width')
width.onchange = () => document.documentElement.style.setProperty('--width', width.value + 'px')
let edge
el.addEventListener('touchstart', e=>{
    const touch=e.touches[0]
    edge=touch.clientX-el.getBoundingClientRect().left<30?touch:null
},{passive:true})
el.addEventListener('touchend', e=>{
    const touch=e.changedTouches[0]
    if(edge && touch.clientX-edge.clientX>72 && Math.abs(touch.clientY-edge.clientY)<60){
        const back=el.querySelector('[data-act=back]')
        if(back)back.click()
        else if(history.length){page=history.pop();render()}
        else if(page===0)go(2)
    }
    edge=null
},{passive:true})
el.oncontextmenu=e=>{
    if(e.target.closest('[data-act=open1]')){e.preventDefault();go(16)}
}
go(Number(root.dataset.screen), true)
})()

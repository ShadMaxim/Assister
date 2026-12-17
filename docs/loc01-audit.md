# LOC01. Реестр текстов Ritm

Срез рабочей копии Assister от 16.12.2026, включая незакоммиченные файлы. Реестр задаёт границы переноса для [бэклога](../TASKS.md#локализация). Для поиска конкретной строки используйте TSV с путём, номером строки и исходным кодом. В таблицах ниже приведены примеры, а не утверждённые имена ресурсов.

## Повторная проверка

Из корня репозитория запустить на Python 3 без внешних зависимостей.

```sh
python3 scripts/loc01-audit.py > /tmp/assister-loc01.tsv
awk -F '\t' 'NR>1 {print $3, $4}' /tmp/assister-loc01.tsv | sort | uniq -c
awk -F '\t' '$3=="review" && $4=="cyr" {print $1, $2}' /tmp/assister-loc01.tsv | sort | uniq -c
awk -F '\t' '$3=="review" && $4=="lat" && /Text\(|contentDescription|label =|title =|setTitle|placeholder/' /tmp/assister-loc01.tsv
rg -n 'contentDescription|paneTitle|\.message\b|messageForUser|\.setContentTitle|NotificationChannel|UsageDescription' apps shared -g '*.kt' -g '*.kts' -g '*.plist'
rg -n '[а-яА-ЯёЁ]' supabase/migrations -g '*.sql'
```

[Скрипт](../scripts/loc01-audit.py) читает файлы Git и новые неигнорируемые файлы в apps, shared и supabase/functions. Включает Kotlin, Gradle Kotlin DSL, Swift, Objective-C, plist, strings, XML и TypeScript. Последняя команда отдельно проверяет SQL. TSV содержит фрагменты исходников, хранить локально. Для сравнения с будущим состоянием сохранить исходный TSV до начала переноса.

| Вид строк | Кириллица | Латиница без кириллицы | Прочие |
| --- | ---: | ---: | ---: |
| review — кандидаты для разбора | 1537 | 2376 | 21 |
| preview — каталог preview и аннотации Preview | 588 | 48 | 0 |
| test — тестовые наборы исходников | 1820 | 3697 | 20 |

Единица подсчёта — строка кода с кавычками, часть многострочного литерала Kotlin или элемент string. Алфавит определён по всей строке, включая имена функций. Например, `Text("✓")` попадёт в lat. В одной строке бывает несколько подписей. В review остаются встроенные тела превью, SQL, отладочные задачи Gradle, комментарии в конце строки и технические константы. Динамические значения без литерала искать по цепочке от UI до источника. Эти числа нельзя использовать как количество переводов или готовый список нарушений LOC18.

## Общий интерфейс и экраны

Пути фич заданы относительно `shared/feature`. Для каждой фичи проверять impl, api и существующие ui-shared, ui-desktop и ui-mobile. Столбец «Строк» показывает review с кириллицей по всей группе. Примеры на одной платформе помогают найти соответствующие состояния на другой.

| Группа | Строк | Источник и пример | Перенос |
| --- | ---: | --- | --- |
| shared/core/ui | 36 | AssisterUndoNotice.kt — «Отменить действие» в семантике. DeadlinePicker.kt — «Время дедлайна», «ДД.ММ.ГГГГ» | LOC05, маски и формат LOC06 |
| shared/core/time | 1 | WeekDateFormat.kt — «янв», «фев». Сверить с маской ручного ввода дат | LOC06 |
| root | 113 | DroidNav.kt — «Моя неделя». DefaultRootComponent.kt передаёт «Входящие» в конфигурацию архива. Проверить Sidebar и сводку недели | LOC08, сводка LOC12 |
| settings | 250 | SettingsScreen.kt — «ВРЕМЯ». SettingsStore.kt — «Не удалось загрузить настройки времени». AccountSettings.kt — Email. AccountMessage.kt — «Аккаунт удалён…» | LOC09, выбор языка LOC04 |
| board | 239 | BoardScreen.kt — «Загрузка проектов…». BoardUiStateMapper.kt — «Снова в работе». Включить карточку, историю, действия колонок и подтверждения | LOC10, стандартные имена LOC16 |
| inbox | 78 | InboxUiStateMapper.kt — «Перемещено «…»», «выполнено …». InboxCardRow.kt — «M — разобрать» | LOC11, даты LOC06 |
| quickadd | 63 | QuickAddUiStateMapper.kt — «Без проекта задача уйдёт…». Поле chip.key («дедлайн») читают QuickAddChip и QuickAddChipButton в тексте и описании | LOC11 |
| week | 69 | MyWeekUiStateMapper.kt собирает «все проекты · … открыто». Проверить шапку, группы и пятничный обзор | LOC12, числа LOC03 и LOC06 |
| weekarchive | 39 | WeekArchiveScreen.kt — «Поиск в архиве», «пустые недели скрыты». DefaultWeekArchiveComponent.kt — подсказка о возврате с двумя датами | LOC12, даты LOC06 |
| search | 84 | SearchScreen.kt — «Назад из поиска». SearchStore.kt — «Карточка больше недоступна.» | LOC13 |
| voice | 135 | VoiceSheetContent.kt — paneTitle «Голосовая команда». VoiceStore.kt — «Диктовка комментария», «ru-RU · на устройстве» | LOC14, статус в настройках LOC09 |
| sync | 119 | SyncUiMapper.kt — «Локальный режим», «Требуется вход». Проверить DesktopSyncUi и MobileSyncUi, включая выход и удаление | LOC15 |

## Платформы и запуск

| Место | Источник и пример | Решение |
| --- | --- | --- |
| Android и Desktop, первый запуск | AndroidWelcomeScreen.kt и WelcomeScreen.kt — «Неделя, которая закрывается сама». Main.kt подставляет it.message в «Не удалось сохранить профиль…» | LOC09, безопасная причина LOC07 |
| Desktop, строка меню и трей | MenuContent.kt — «БЛИЖАЙШИЕ ДЕДЛАЙНЫ», счётчики открытых и выполненных. WindowsSystemTray.kt — «Быстро добавить…» | LOC08. Windows проверена только по коду |
| Android, системный диалог | MainActivity.kt — «Точные напоминания», «Открыть настройки», «Позже» | LOC08, включая текст вне Compose |
| Android и Desktop, уведомления | core/system, AndroidDeadlineReminders.kt и DesktopDeadlineReminders.kt — «Срок задачи истёк». Android-канал «Сроки задач» | LOC08. Проверить уже созданный канал, сохранить ID и заголовок самой карточки |
| Desktop и Android, файлы | core/files, DesktopFilePicker.kt — «Выгрузить данные». AndroidFileWriter.kt — «Не удалось открыть выбранное место» | LOC08 для заголовка, LOC07 и LOC15 для сбоя. Системные кнопки выбирает ОС |
| macOS, разрешения | apps/desktop/build.gradle.kts и shared/core/speech/impl/native/macos/Info.plist — «Микрофон нужен для голосовых команд Ritm.» и описание распознавания речи | LOC08 для обоих пакетов, проверить язык ОС отдельно от языка приложения |
| macOS, Windows, автозапуск и сочетания | core/system, MacGlobalHotKey.kt и WindowsLoginItemService.kt — сбои помощника, вывод процесса | LOC07 и LOC09. Показывать понятную причину, исключить текст процесса |
| Речь, Android и macOS | core/speech, AndroidSpeechRecognizer.kt, MacSpeechRecognizer.kt, SpeechHelper.swift — «Микрофон недоступен». Учитывать UnavailableSpeechRecognizer.kt | LOC07 и LOC14. Сохранить служебные поля type и message |
| Android, оформление и бренд | apps/android/src/main/AndroidManifest.xml — Ritm. В res проверены темы, сплеш, цвета, векторные ресурсы, правила экспорта данных | LOC08 проверяет неизменность бренда. Текстовых каталогов Android в срезе нет |

## Хранилище, импорт и границы перевода

| Источник | Пример и решение |
| --- | --- |
| data/board, RoomBoardRepository.kt | LOC07 и LOC10 для UndoResult.Conflict «Карточка или её прежнее место изменились после действия.». LOC16 для записываемых «Текущая неделя», «Следующая неделя», «Позже». Совпадение строки с шаблоном не доказывает системное происхождение |
| RoomSyncRepository.kt | LOC07 и LOC15 для подписей «Перемещение», «Колонка → …». Сохранить y01_move_card и другие ключи операций. LOC16 для подстановки «Текущая неделя» при отсутствии имени |
| data/trello, TrelloJsonParser.kt | LOC07 и LOC15 для диагностики «Файл не является корректным JSON-объектом Trello.». Сохранить код InvalidJson, путь JSON и содержимое доски |
| data/prototype, PrototypeImport.kt и PrototypeImportStep.kt | «нет файла прототипа» и «Перенос данных прототипа» относятся к диагностике запуска. При выводе результата пользователю использовать LOC15. Импортированные имена проверить в LOC16 |
| domain/api, VoiceBatchParser.kt | LOC07 и LOC14 для error «Не указан заголовок карточки». Исходное предложение пользователя сохранить |
| Пользовательские данные | card.title, projectName, columnName, комментарии, метки, расшифровка речи и запрос поиска остаются параметрами. В LOC10–LOC16 переводить только окружающую фразу, включая порядок параметров и кавычки |
| Команды и поиск | DefaultParseCommandUseCase.kt — «создай», DefaultResolveCommandDatesUseCase.kt — «завтра», DefaultMatchCommandUseCase.kt — «андроид», RussianStemmer.kt — окончания. Сохранить словари, ru-RU и индексацию. Регрессия LOC13 и LOC14 |
| Латиница и клавиши | Email в AccountSettings.kt — подпись LOC09. В «Esc — закрыть» из QuickAddScreen.kt локализовать подсказку целиком в LOC11. Сохранить физические клавиши, Ritm, Google и системные идентификаторы |
| Логи и контракты | AssisterApplication.kt — Log.e с результатом шага. HttpsAuthTransport.kt — Auth response exceeds limit. Внутренние проверки, SQL, поля JSON и коды серверных ответов не переводить. LOC07 исключает утечку сырых сообщений в интерфейс |
| Тесты и превью | SettingsPreviewData.kt — «пн 07.12.2026 00:00». Встроенные примеры AssisterUndoNotice.kt — «Подготовить релиз». Фикстуры, имена Preview и тексты отладочных Gradle-задач исключить. В тестах реальных экранов явно выбирать локаль |

## Передача в следующие задачи

В LOC02 завести общие ключи и группы по фичам. В LOC03 проверить перестановку параметров на сообщениях архива и множественные формы на сводке недели. В LOC18 отделить тестовые функции от рабочего кода в одном файле и проверять места вывода независимо от алфавита. В LOC19 повторить команды и разобрать остаток по назначению, включая платформенные строки. Проверка LOC01 статическая, запуск приложения и проверка отображения относятся к задачам переноса.

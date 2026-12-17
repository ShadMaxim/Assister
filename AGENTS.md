# Assister — инструкции для агентов

Приложение для недельного планирования на Kotlin Multiplatform и Compose Multiplatform. Собирается для macOS (desktop JVM) и Android; Windows — следующий этап.

Источники правды:

- `PRODUCT_SPEC.md` — поведение продукта, правила закрытия недели, этапы.
- `design/DESIGN.md` и `design/tokens.json` — интерфейс и токены темы.
- `docs/` — результаты технических проверок этапа 0.

## Команды

Нужен JDK 21.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./gradlew :apps:desktop:run                      # запустить приложение
./gradlew desktopTest                            # все тесты
./gradlew compileKotlinDesktop                   # собрать все модули
./gradlew :apps:desktop:createDistributable      # собрать .app
./gradlew :apps:android:assembleDebug            # собрать APK
```

Об успехе сборки суди по строке `BUILD SUCCESSFUL` или `BUILD FAILED`, а не по коду выхода конвейера с `| tail`.

## Модули

```text
build-logic/                    convention plugins (included build)
apps/desktop/                   точка входа desktop: окно, трей и меню, граф Metro, жизненный цикл Decompose
apps/android/                   точка входа Android: Application с графом Metro, Activity с корнем Decompose
shared/core/coroutines/         AppDispatchers
shared/core/konsist/            архитектурные проверки на Konsist: слои use case/repository, KMP API-границы, DI-фабрики, bindings UI, блокирующие корутины, stdout, Android-зависимости use case и стабильные ключи lazy-списков
shared/core/database/           Room: AssisterDatabase, сущности, DAO, AssisterMigrations, схемы в schemas/
shared/core/decompose/          componentScope, Store → StateFlow UI-состояния, labels
shared/core/di/                 общая StoreFactory MVIKotlin
shared/core/time/               Clock и часовой пояс аккаунта
shared/core/platform/{api,impl} HostOs, AppDirectories (каталог профиля), AppInfo
shared/core/files/{api,impl}    FilePicker, FileWriter
shared/core/speech/{api,impl}   SpeechRecognizer; impl/native/macos — Swift-помощник распознавания
shared/core/system/{api,impl}   запуск при входе, фоновый режим, глобальное сочетание; impl/native/macos — помощники
shared/core/startup/            AppStartup и StartupStep: подготовка профиля при запуске, порядок — StartupOrder
shared/core/ui/                 тема AssisterTheme (AssisterFormFactor, shortcuts), шрифты, общие компоненты
shared/core/render/             Renderer: контракт экрана XxxUi в api фичи
shared/domain/api/              модели, контракты репозиториев и use case
shared/domain/impl/             use case и календарь недель
shared/data/board/              BoardRepository на Room, ключи сортировки (только общий код)
shared/data/prototype/          перенос базы первого прототипа в Room (только desktop)
shared/data/trello/             разбор JSON доски Trello
shared/feature/root/{api,impl,ui-*}       корень навигации (ChildStack, RootLayout) и оболочка: боковая панель, нижняя навигация
shared/feature/board/{api,impl,ui-*}      доска проекта и архив проектов
shared/feature/week/{api,impl,ui-*}       «Моя неделя»
shared/feature/inbox/{api,impl,ui-*}      «Входящие»
shared/feature/quickadd/{api,impl,ui-*}   «Быстро добавить»
shared/feature/search/{api,impl,ui-*}     поиск и команды
shared/feature/settings/{api,impl,ui-*}   настройки
shared/feature/voice/{api,impl,ui-*}      голосовые команды
shared/feature/weekarchive/{api,impl,ui-*} архив закрытых недель проекта и «Входящих»
```

`ui-*` — UI по форм-фактору: `ui-desktop` подключает только desktop-приложение, `ui-mobile` — только Android, `ui-shared` — общие части экранов фичи (есть у `board`, `week`, `weekarchive`, `voice`, `settings`, `inbox`, `quickadd`, `search`, `root`).

Новый модуль — каталог с `build.gradle.kts` и строка `include(...)` в `settings.gradle.kts`. Модули подключаются типобезопасно: `implementation(projects.shared.core.ui)`. В KMP-модулях зависимости объявляются в source set (`commonMain`, `desktopMain`, `androidMain`): конфигураций `implementation` и `api` вне source set у них нет. Модуль применяет один convention plugin по слою:

| Плагин | Для чего |
| --- | --- |
| `assister.kmp.library` | общий KMP-модуль без Compose; цели desktop и Android |
| `assister.kmp.compose` | KMP-модуль с Compose |
| `assister.desktop.application` | `apps/desktop`: только цель desktop JVM, Compose и Metro |
| `assister.metro` | добавить к модулю с аннотациями Metro |
| `assister.feature.api` | `feature/<name>/api` |
| `assister.feature.impl` | `feature/<name>/impl` (уже включает Metro, MVIKotlin, Decompose, core и domain api) |
| `assister.feature.ui` | `feature/<name>/ui-desktop`, `ui-mobile`, `ui-ios`, `ui-shared` (уже включает Compose, Decompose, Metro, `shared:core:ui`, `shared:core:render`; проверяет зависимости UI-модулей) |

Версии библиотек — только в `gradle/libs.versions.toml`.

## UI для iPhone

Решение IOS02 от 17.12.2026. Фичи iOS получают отдельные модули `shared/feature/<name>/ui-ios` и реализации `IosXxxUi` в `app.assister.<фича>.ui.ios`. Используй `assister.feature.ui`, контракт XxxUi, Metro и общий стек Decompose. Общие элементы — в ui-shared своей фичи. Запрещены зависимости на ui-mobile, ui-desktop, impl и UI других фич. В Android сохраняется ui-mobile.

- [Локальный холст iOS](design/ios.html) и [правила](design/DESIGN.md#ios--список-ios). Размеры — AssisterSizes.Ios. Кнопка назад и свайп от левого края обращаются к одному стеку. Сначала закрывается открытая панель.
- `./gradlew -Passister.ios=true projects` показывает десять каркасов ui-ios. Без свойства эти модули исключены. Пока применяется существующий KMP-плагин с целями JVM и Android. Kotlin/Native и Xcode планируются в IOS04–07, экраны Compose в IOS09. Регистрация каркасов не подтверждает наличие сборки iOS.

## Как добавить

- **Фичу:** модули `api`, `impl`, нужные `ui-*` и строки `include(...)`. В `api` — `XxxComponent` с `Factory`, `XxxUiState`, `XxxIntent`, `XxxUi`; в `impl` — `DefaultXxxComponent`, Store, маппер; в `ui-desktop`/`ui-mobile` — `DesktopXxxUi`/`MobileXxxUi`, общие части — в `ui-shared`. Затем `Child` в `RootComponent`, `XxxUi` в конструкторах `DesktopRootUi` и `MobileRootUi`, `ui-desktop` — в `apps/desktop`, `ui-mobile` — в `apps/android`.
- **Платформенную возможность:** `shared/core/<x>/api` (интерфейс, `assister.kmp.library`) и `shared/core/<x>/impl` (реализации и привязки Metro в `desktopMain`/`androidMain`, плюс `assister.metro`). Фичи и домен подключают `api`, приложения — `impl`. Разные реализации macOS и Windows выбирает привязка по `HostOs` (образец — `DesktopSystemBindings`).
- **Источник данных:** модуль `shared/data/<источник>`; код только одной платформы — в своём модуле с кодом в `desktopMain` или `androidMain`, его подключает только нужное приложение (образец — `data/prototype`).
- **Шаг запуска:** класс `StartupStep` с `@ContributesIntoSet(AppScope::class)` рядом с кодом и место в `StartupOrder`.

## Устройство фичи

- `api` — интерфейс `XxxComponent` с `uiState: StateFlow<XxxUiState>`, `onIntent(...)` и `fun interface Factory`; `@Immutable` UI-состояние со списками `ImmutableList`; интенты. Никаких реализаций и доменных типов в контракте.
- `impl` — `DefaultXxxComponent` (`@AssistedInject`, фабрика `@AssistedFactory` с `@ContributesBinding(AppScope::class)`), MVIKotlin Store в `store/` (`Intent → Executor → Message → Reducer → State`, `State.Initial`), маппер `State → UiState` в `mapper/`. Store вызывает use case, не репозиторий.
- `api` содержит и контракт экрана `XxxUi : Renderer<XxxComponent>`. Реализации `DesktopXxxUi` и `MobileXxxUi` с `@ContributesBinding(AppScope::class)` лежат в `ui-desktop` и `ui-mobile`, общие части — в `ui-shared`. Пакеты: `app.assister.<фича>.ui.desktop`, `.ui.mobile`, общие — `app.assister.<фича>.ui`. Префиксов `Android`/`Desktop` в именах нет.
- `XxxContent(component, modifier)` собирает `uiState` и передаёт интенты. Внутренний `XxxScreen(state, onIntent)` рендерится в тестах.
- Переходы экрана не передаются колбэками в UI: родитель отдаёт их в фабрику компонента (`BoardNavigation`, `onClose`, `onDismiss`), экран отправляет интент или вызывает метод компонента. Системное «назад» на телефоне ловит экран `ui-mobile` через `BackHandler` из `ui-backhandler` и отправляет интент; когда можно закрыть, решает компонент.
- Новый раздел — отдельная фича `shared/feature/<name>`; в корень он подключается отдельным `Child` в `RootComponent`, а его `XxxUi` внедряется в конструкторы `DesktopRootUi` и `MobileRootUi`. В `root` остаются только навигация и оболочка. Граф приложения отдаёт `RootUi`.
- Навигация общая для desktop и телефона: экраны вызывают методы `RootComponent`, а какой стек строить, решает `RootLayout`, переданный фабрике корня. Переходы, выбор активного проекта и возврат «назад» не пишутся в UI.
- Образец — фича `board`. Если в Assister нет ответа, как что-то сделать, образцом служит проект android-native (подробности — в скиле `dev-assister`).

## Правила

- `api` и `ui-*` не зависят от `impl`; `ui-desktop` и `ui-mobile` не зависят друг от друга и от UI других фич — только от своего `ui-shared` и контрактов `XxxUi`. Convention plugins роняют сборку при нарушении; тестам можно подключать UI других фич.
- Репозиторий внедряется только в use case. Компоненты и сторы получают use case.
- Каждый контракт use case размещается в отдельном Kotlin-файле с тем же именем: один файл — один интерфейс use case.
- В интерфейсе только токены `AssisterTheme`, `AssisterSpacing`, `AssisterSizes`, `AssisterRadius`. Нет нужного значения — добавь токен в `design/tokens.json` и в `shared/core/ui`; `TokensSyncTest` проверит, что они совпадают.
- Время и часовой пояс — только через `Clock` и `AccountTimeZoneProvider`. Граница недели — понедельник 00:00 по поясу аккаунта (`WeekCalendar`).
- Данные экрана хранятся в Store. Текст в поле ввода до отправки может жить в локальном состоянии Compose.
- Корутины — в `componentScope` компонента или `scope` экзекьютора, диспетчеры — через `AppDispatchers`.
- Данные пользователя лежат в `~/Library/Application Support/Assister/`: `assister-room.db` — рабочая база Room, `assister.db` — база первого прототипа. Её данные один раз переносятся в Room при запуске (`PrototypeImport`), а сам файл остаётся нетронутым как резервная копия. Тесты работают с базой в памяти и временными файлами; в проверках файлы пользователя не меняй.
- Схема базы под синхронизацию: UUID с устройства, ключи сортировки `SortKeys` вместо номеров позиций, время изменения и отметка удаления, назначение колонки в `kind`. Каждая запись идёт одной транзакцией DAO вместе с операцией в журнале `operations`.
- Изменение схемы — новая `version` в `AssisterDatabase`, экспортированный JSON в `shared/core/database/schemas/`, миграция и тест на неё. Данные при миграции не удаляются.
- Платформенный код — в `desktopMain` и `androidMain`; `commonMain` не использует API только одной платформы (например, `onPointerEvent`).
- Платформенная возможность — пара модулей `shared/core/<x>/api` (интерфейс в `commonMain`) и `shared/core/<x>/impl` (реализации в `desktopMain` и `androidMain`), как в android-native. Фичи и домен зависят только от `api`, приложения подключают `impl`.
- Подготовка профиля при запуске — шаги `StartupStep` с `@ContributesIntoSet(AppScope::class)` рядом со своим кодом; `AppStartup` выполняет их по `StartupOrder` на обеих платформах. Новый шаг запуска не пишется в `Main.kt` или `Application`. Недели на границе, пока приложение открыто, закрывает `WeekBoundaryMonitor`.
- ОС определяется один раз — внедряемым `HostOs`. macOS и Windows различаются привязкой в `desktopMain` по `HostOs`, а не проверками `os.name`; подписи сочетаний — `AssisterTheme.shortcuts`. На Android подключён системный адаптер речи (A16). Не считай версию API и предпочтение офлайн-режима подтверждением наличия модели ru-RU. Выбор движков описан в T14 в `PRODUCT_SPEC.md`. На Android и macOS доступны ручной обмен и опциональный автообмен в активном приложении (Y06, docs/y06-automatic-sync.md). Проверка импорта описана в `docs/a21-android-import-acceptance.md`. Сквозная проверка двух клиентов ведётся отдельно в A23 и Y14. Открытые решения этапа 0 перечислены в `PRODUCT_SPEC.md`, без решения пользователя их не выбирай.

## Проверка

- `./gradlew desktopTest` — юнит-тесты, тесты архитектуры (`shared/core/konsist`), сверка токенов и рендер экранов без окна. Новое правило архитектуры, которое не проверяет convention plugin, добавляй в `ArchitectureTest`.
- Снимки рендера: `shared/core/ui/build/theme-preview/` и `shared/feature/<фича>/ui-*/build/screen-preview/`. Снимок экрана запущенного приложения может быть недоступен без разрешения на запись экрана, поэтому внешний вид проверяется по этим PNG.
- На машине могут работать другие экземпляры приложения: свой процесс определяй по запущенной задаче Gradle, а не по имени класса.

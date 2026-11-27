# Проверка Room KMP на macOS

Проверка этапа 0 выполнена в изолированном временном Gradle-проекте на macOS с JDK 21 и Gradle 9.7.0. Исходная база и код приложения в ней не участвовали.

Проверенная комбинация:

- Kotlin Multiplatform 2.4.21.
- Room 3.0.3 и androidx.sqlite bundled 2.7.1.
- KSP 2.3.12 с обработчиком `kspDesktop`.
- Metro 1.4.5.

В `commonMain` описаны entity, DAO, `RoomDatabase` и внедряемый сервис. KSP сгенерировал desktop-реализацию Room, Metro создал граф с поставщиком базы. На JVM приложение создало отдельную временную SQLite-базу, записало и прочитало строку через DAO, затем закрыло базу. Gradle завершился успешно с `ROOM_SPIKE_OK`.

Room 3 Gradle plugin в проверенной конфигурации настраивался через `configure<androidx.room3.gradle.RoomExtension> { schemaDirectory(...) }`. Компилятор выдал предупреждение о beta-статусе expect/actual классов, в том числе сгенерированного Room конструктора.

Проверка подтверждает совместимость для данного простого сценария на macOS. Android, Windows, миграция JDBC-базы прототипа, схема синхронизации, наблюдение через Flow и упаковка `.app` с Room требуют отдельных проверок при реализации. Версии являются результатом проверки, окончательный выбор версии и подключение к основному проекту выполняются при реализации базы.

Официальная документация: [Room KMP](https://developer.android.com/kotlin/multiplatform/room), [Room 3](https://developer.android.com/jetpack/androidx/releases/room3), [Metro Multiplatform](https://zacsweers.github.io/metro/latest/multiplatform/).

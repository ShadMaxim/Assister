# Решение по дистрибутиву Windows — N07

Дата исследования: 03.12.2026. Цель текущего этапа — локальная бета для личного использования. На доступном стенде Windows нет.

## Выбор

Для первого Windows-пакета выбран Compose MSI с установкой для текущего пользователя (`perUserInstall`) и постоянным UpgradeCode (`upgradeUuid`). Формат согласуется с уже используемым Compose Desktop distribution и не требует вводить Conveyor только ради установщика. MSI не включает автоматический обновлятор: обновление выполняется запуском следующей MSI-версии с тем же UpgradeCode.

В `apps/desktop/build.gradle.kts` добавлен `TargetFormat.Msi`. Значение UpgradeCode должно оставаться неизменным во всех последующих версиях приложения. Версия MSI должна соответствовать формату `MAJOR.MINOR.BUILD`; перед выпуском нужно убедиться, что Windows package version задана явно и что номер сборки увеличивается между релизами.

## Связь с речью и идентичностью пакета

Compose MSI — традиционный Windows installer и сам по себе не предоставляет MSIX package identity. Документация Microsoft требует package identity для `Windows.Media.SpeechRecognition`. Поэтому текущий выбор предполагает, что для N06 будет проверяться Whisper. Если Windows-приёмка покажет, что необходим системный API, нужно вернуться к выбору MSIX или отдельно исследовать package identity для unpackaged приложения.

## Подпись и ограничения

Подпись MSI не настроена: в репозитории и доступном окружении не подтверждены сертификат и закрытый ключ Windows publisher. Для личной тестовой установки потребуется определить тестовый сертификат и доверить его только тестовой Windows-системе либо получить сертификат издателя. Неподписанный пакет не следует считать готовым для распространения.

Windows MSI нельзя собрать на macOS через Compose `jpackage`; конфигурация в Gradle здесь лишь подготавливает задачу. Локальная Gradle-проверка конфигурации также не завершилась: wrapper не смог создать lock-файл в `~/.gradle`, который находится за пределами разрешённой для записи рабочей области. Поэтому DSL после изменения ещё не подтверждён сборкой. Следующая проверка требует Windows:

1. Собрать MSI версии 1.0.0 и установить для текущего пользователя в чистый тестовый профиль.
2. Запустить приложение и создать тестовые данные в `APPDATA/Assister`.
3. Собрать версию 1.0.1 с тем же UpgradeCode, установить поверх первой и проверить сохранность базы и настроек.
4. Проверить реакцию на неподписанный/повреждённый пакет, затем системное удаление и фактическую судьбу пользовательских данных.
5. Записать версию Windows, идентичность сертификата, результат подписи и результаты установки/обновления/удаления.

## Источники

- [Compose Multiplatform: native distributions](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html) — MSI, отсутствие кросс-сборки, per-user установка и UpgradeCode.
- [Microsoft: Speech recognition](https://learn.microsoft.com/en-us/windows/apps/develop/input/speech-recognition) — требование package identity для Windows Speech API.
- [Microsoft: package identity](https://learn.microsoft.com/en-us/windows/apps/desktop/modernize/package-identity-overview) — установка и обновление packaged applications как пакета.
- [Отчёт T10](distribution-evaluation.md) — ранее проверенные варианты распространения и доступы к подписи.
- [Отчёт T15](t15-acceptance.md) — проверка замены локального app-image на macOS; она не подтверждает поведение Windows MSI.

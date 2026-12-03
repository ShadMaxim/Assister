# Распространение Assister — T10

Проверка 28.11.2026. Текущая цель — личное использование на macOS. Apple Developer Program и Developer ID у владельца отсутствуют.

## Результат проверки

`JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew :apps:desktop:createDistributable --console=plain` на macOS 15.7.5 завершилась с `BUILD SUCCESSFUL` и создала `apps/desktop/build/compose/binaries/main/app/Assister.app`. `codesign -dv` показал ad hoc подпись, `app.assister.desktop` и отсутствие TeamIdentifier. `security find-identity -v -p codesigning` вернул 0 действующих удостоверений в доступной связке ключей. Запуск полученного пакета, установку, обновление, микрофон и идентичность между сборками здесь не проверяли.

## Варианты

- **Compose для локального использования.** Уже настроена сборка `.app` и DMG для macOS. Версию можно собирать и обновлять вручную. Для автоматического обновления понадобится отдельный механизм. Стандартные пакеты Windows — MSI и EXE, сборка под соответствующую ОС. [Документация Compose](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html).
- **Conveyor.** Поддерживает обновляемые пакеты, подпись и нотаризацию macOS, MSIX на Windows. Для обновлений с localhost предусмотрено бесплатное тестирование. По прайсу на дату проверки стандартная подписка — $45 в месяц без НДС, открытые проекты под OSI-лицензией бесплатны. Применимость условий к личному закрытому проекту и схеме обновлений вне localhost нужно уточнить у поставщика. [Цены](https://hydraulic.dev/pricing.html), [форматы](https://conveyor.hydraulic.dev/22.2/faq/output-formats/), [подпись Windows](https://conveyor.hydraulic.dev/14.3/configs/windows/).

Согласовано использовать для личного пользования Compose и ручные локальные обновления. Для Windows подготовлена конфигурация Compose MSI с установкой для текущего пользователя и постоянным UpgradeCode; пакет должен собираться на Windows. MSI не даёт package identity MSIX, поэтому системный Windows Speech API с этим выбором несовместим без дополнительного шага регистрации identity. Для N06 предпочтителен Whisper; если Windows-проверка потребует системный Speech API, формат установки нужно пересмотреть. Автообновление и Conveyor/MSIX пока не выбраны; лицензию Conveyor и свойства пакета нужно перепроверить перед выпуском.

## Доступы и ограничения

- Для локальной сборки на этом Mac хватает JDK 21 и текущей конфигурации. Практическую установку и запуск следует проверить отдельно, не затрагивая пользовательскую базу.
- Для распространения за пределами Mac через Developer ID и нотаризацию нужен Apple Developer Program, сертификат Developer ID Application с закрытым ключом и доступ для отправки в сервис Apple. Для установочного PKG может понадобиться Developer ID Installer. Нотаризацию и работу Gatekeeper здесь не проверяли. [Apple Developer ID](https://developer.apple.com/developer-id/), [требования нотаризации](https://developer.apple.com/documentation/security/notarizing-macos-software-before-distribution).
- Для подписанного MSIX потребуется доступный ключ и сертификат либо путь Microsoft Store. Самоподпись потребует доверия сертификату на целевом устройстве. Установка, идентичность пакета, Windows Speech и обновление Windows не проверены. [Подпись Conveyor](https://conveyor.hydraulic.dev/14.3/configs/windows/).
- Для автоматических обновлений понадобится стабильный источник публикации и доступ к нему, а также защита и сохранение ключей подписи выбранного механизма. Проверка обновления и сохранности профиля относится к T15.

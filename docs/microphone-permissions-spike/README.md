# Проверка разрешений macOS — T11

Изолированный Swift AppKit-прототип запрашивает разрешения микрофона и Speech по нажатию кнопок и показывает ответ системы. Сам звук не записывается, база Assister не используется. Это тест разрешений нативного процесса, а не упаковки через Compose или взаимодействия JVM и Swift.

На macOS 15.7.5 собран `.app` с идентификатором `app.assister.permissionstest`, `NSMicrophoneUsageDescription`, `NSSpeechRecognitionUsageDescription` и entitlement `com.apple.security.device.audio-input`. Ad hoc подпись с hardened runtime прошла `codesign --verify --strict`. Окно открыто, приложение сообщило «Микрофон: разрешён» и «Распознавание: разрешено». После закрытия окна и повторного запуска оба разрешения также вернули статус «разрешено». Пользователь подтвердил получение разрешений. Первоначальные системные запросы не наблюдались инструментом. Отдельная копия с другим bundle ID также вернула разрешение микрофона, поэтому отказ пока не подтверждён. Developer ID и нотаризация недоступны. Для реальной сборки с JVM и дочерним процессом необходима отдельная проверка того, какой исполняемый файл получает разрешения и entitlements.

Воспроизведение в отдельном временном каталоге:

```sh
mkdir -p /tmp/assister-permissions-test/Probe.app/Contents/MacOS
cp docs/microphone-permissions-spike/Info.plist /tmp/assister-permissions-test/Probe.app/Contents/Info.plist
swiftc -module-cache-path /tmp/assister-permissions-test/cache docs/microphone-permissions-spike/Main.swift -o /tmp/assister-permissions-test/Probe.app/Contents/MacOS/AssisterPermissions
codesign --force --sign - --options runtime --entitlements docs/microphone-permissions-spike/entitlements.plist /tmp/assister-permissions-test/Probe.app
codesign --verify --strict --verbose=2 /tmp/assister-permissions-test/Probe.app
open /tmp/assister-permissions-test/Probe.app
```

## Проверка JVM с дочерним Swift-процессом

Во временный app-image `jpackage` добавлен подписанный Swift-помощник. Подписанный ad hoc JVM-лаунчер с hardened runtime сначала не загрузил `libjli.dylib` из-за проверки Team ID. В отдельном эксперименте запуск прошёл после добавления исключений `disable-library-validation` и `allow-jit`. Дочерний процесс вернул `microphone=0` и `speech=0`, то есть оба статуса не определены для этого контекста. Разрешения не запрашивались. Исходники эксперимента сохранены в `jvm-probe/`. Эти исключения исследовательские, решение для итогового приложения не принято.

Дополнительно собран отдельный JVM app-image с вложенным Swift `.app` и кнопкой запуска дочернего процесса. Подпись вложенного приложения и внешнего пакета прошла `codesign --verify --deep --strict`. JVM-окно и окно дочернего Swift-помощника открылись. Пользователь подтвердил, что видел оба системных запроса и разрешил их. Повторный запуск JVM и помощника также подтверждён. Инструмент отдельно не наблюдал исходные системные запросы и не подтвердил отказ. Исходник JVM-лаунчера сохранён как `jvm-probe/Bridge.java`; стенд пока не считается проверкой Compose/JVM.

### Запросы и отказ из JVM-пакета

При первом запросе распознавания дочерний процесс завершился с `SIGABRT`. Отчёт macOS указал отсутствие `NSSpeechRecognitionUsageDescription`; во внешнем JVM `.app` этого ключа действительно не было, хотя он присутствовал у Swift-помощника. После добавления ключа во внешний пакет и повторной подписи пользователь отклонил системный запрос, а окно показало «Распознавание: отказано». Запрос микрофона ранее был разрешён и окно показало «Микрофон: разрешён». Эксперимент подтверждает необходимость проверять описание разрешения и у внешнего JVM-пакета.

Сборка изолированного JVM-стенда с JDK 21 на macOS:

```sh
JAVA_HOME="$(/usr/libexec/java_home -v 21)" PATH="$(/usr/libexec/java_home -v 21)/bin:$PATH" sh docs/microphone-permissions-spike/jvm-probe/build.sh
```

Стенд использует Swing и `jpackage`. Фактическая сборка Compose, получение речи с микрофона и нотаризация остаются отдельными проверками.

## Проверка Compose — результат T11

На macOS 15.7.5 изолированное приложение Compose Multiplatform 1.12.2 и Kotlin 2.4.21 собрано через `createDistributable` (`BUILD SUCCESSFUL`). Внешний пакет и вложенный Swift `.app` имеют описания для микрофона и Speech, а также ad hoc подпись с hardened runtime. Сборка не связана с рабочей базой приложения. Проверка `codesign --verify --deep --strict` прошла.

Открыто окно Compose, из него запущен Swift-помощник. В окне помощника отображены «Микрофон: разрешён» и «Распознавание: разрешено». После закрытия и повторного запуска помощника из Compose оба статуса сохранились. Отказ распознавания проверен выше на отдельном JVM-стенде. Действия на первом системном запросе Compose инструментом не наблюдались, статус виден в окне. Проверка проводилась на этой машине с ad hoc подписью, без Developer ID и нотаризации. Фактическую запись звука, точность речи и обновление сборки предстоит проверить в последующих задачах.

Воспроизведение из корня репозитория с JDK 21:

```sh
JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew -p docs/microphone-permissions-spike/compose-probe createDistributable --console=plain
sh docs/microphone-permissions-spike/compose-probe/prepare.sh
open docs/microphone-permissions-spike/compose-probe/build/compose/binaries/main/app/AssisterComposeProbe.app
```

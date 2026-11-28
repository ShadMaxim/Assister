# Проверка связи JVM и Swift — T09

На macOS 15.7.5 (Apple Silicon), Swift 6.2.4 и JDK 21 проверен отдельный Swift-процесс, управляемый Kotlin/JVM. Помощник читает команды построчно из stdin и возвращает JSON в stdout. JVM ограничивает ожидание ответа пятью секундами, направляет stderr отдельно, а при завершении отправляет сигнал процессу и ждёт его окончания с принудительным завершением при тайм-ауте.

В двух последовательных запусках JVM получила тестовую русскую строку, сообщение об ошибке и подтверждение начала длительной операции. Отмена завершила процесс и поток чтения в обоих запусках. Результат — `T09_OK`, `BUILD SUCCESSFUL`.

Из корня репозитория:

```sh
mkdir -p docs/speech-process-spike/build
swiftc -module-cache-path docs/speech-process-spike/build/module-cache docs/speech-process-spike/swift/SpeechHelper.swift -o docs/speech-process-spike/build/speech-helper
JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew -p docs/speech-process-spike verifyBridge --console=plain
```

Прототип моделирует ответ и отказ распознавания. Микрофон, системные разрешения, фактический движок речи, ресурсы аудиозаписи и упаковка подписанного приложения не проверялись. Эти проверки относятся к T11–T13. Протокол демонстрационный: форматы и обработка сбоев для готового приложения выбираются при реализации адаптера.

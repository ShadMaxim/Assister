# Стенд глобальных сочетаний — T03

`Hotkey.swift` регистрирует `⌥⌘N` и `⌃⌥⌘F12` через Carbon и пишет статусы и события в `/private/tmp/assister-t03/events.log`. `Info.plist` задаёт отдельный ID. Сборка и запуск из корня репозитория:

```sh
mkdir -p '/tmp/assister-t03/Hotkey T03.app/Contents/MacOS'
cp docs/hotkey-spike/Info.plist '/tmp/assister-t03/Hotkey T03.app/Contents/Info.plist'
swiftc -module-cache-path /tmp/assister-t03/cache docs/hotkey-spike/Hotkey.swift -o '/tmp/assister-t03/Hotkey T03.app/Contents/MacOS/HotkeyT03'
open '/tmp/assister-t03/Hotkey T03.app'
```

`ExclusiveConflict.swift` проверяет две регистрации одного сочетания с `kEventHotKeyExclusive` в одном процессе, освобождение первой и повтор. Результат на проверенном Mac — `first=0`, `second=-9878`, `release=0`, `after_release=0`.

```sh
swiftc -module-cache-path /tmp/assister-t03/cache docs/hotkey-spike/ExclusiveConflict.swift -o /tmp/assister-t03/exclusive-conflict
/tmp/assister-t03/exclusive-conflict
```

Тестовые приложения сохраняют журнал в `/private/tmp/assister-t03` и не используют данные Assister. При повторе старый журнал следует учитывать отдельно от нового запуска.

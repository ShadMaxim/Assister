#!/bin/bash
# Запуск только тестовой копии .app. Родитель создаёт временные Keychain и профиль.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./gradlew :apps:desktop:createDistributable :apps:desktop:desktopTestClasses --console=plain
work="$(mktemp -d "${TMPDIR:-/tmp}/assister-h05.XXXXXXXX")"
trap 'rm -rf "$work"' EXIT
app="$work/Ritm.app"
ditto apps/desktop/build/compose/binaries/main/app/Ritm.app "$app"
lib="$app/Contents/app"
"$JAVA_HOME/bin/jar" cf "$lib/h05.jar" -C apps/desktop/build/classes/kotlin/desktop/test .
sed -i '' 's/^app.mainclass=app.assister.desktop.MainKt$/app.mainclass=app.assister.desktop.AccountPersistenceCheckMainKt\
app.classpath=$APPDIR\/h05.jar/' "$lib/Ritm.cfg"
grep -Fxq 'app.mainclass=app.assister.desktop.AccountPersistenceCheckMainKt' "$lib/Ritm.cfg"
codesign --force --deep --sign - "$app"
codesign --verify --deep --strict "$app"
export H05_TEST_LAUNCHER="$app/Contents/MacOS/Ritm"
if ! "$H05_TEST_LAUNCHER" true >"$work/session.log" 2>&1; then
    grep -E 'Exception|Error|ошибк|Не удалось' "$work/session.log" | grep -Ev 'test-(access|refresh|password)' >&2 || true
    exit 1
fi
if grep -Eq 'test-(access|refresh|password)' "$work/session.log"; then
    echo 'Маркер секрета обнаружен в журнале' >&2
    exit 1
fi
grep -Fxq H06_ISOLATED_PERSISTENCE_HARNESS_OK "$work/session.log"
echo H05_MAC_APP_OK

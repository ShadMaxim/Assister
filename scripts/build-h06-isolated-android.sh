#!/bin/sh
# Сборка отдельного тестового пакета; обычные исходники не изменяются.
set -eu
ROOT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$ROOT_DIR"
JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew :apps:android:assembleDebug -PassisterIsolatedTest=true --console=plain --offline

# Assister

Приложение для недельного планирования на Kotlin Multiplatform и Compose Multiplatform. Архитектура — Decompose, MVIKotlin и Metro, модули фич разделены на `api`, `impl` и `ui`. Устройство проекта и правила разработки описаны в [AGENTS.md](AGENTS.md).

## Запуск на macOS

Установите JDK 21. Gradle Wrapper загрузит зависимости при первой сборке.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./gradlew :apps:desktop:run
```

Чтобы собрать локальное приложение `.app`, запустите `./gradlew :apps:desktop:createDistributable`. Gradle сохранит его в `apps/desktop/build/compose/binaries/main/app/`. Тесты запускаются командой `./gradlew desktopTest`.

## Архитектурные тесты Konsist

Тесты модуля `shared/core/konsist` проверяют архитектурные соглашения по исходникам проекта. Чтобы запустить только их, выберите JDK 21 и выполните:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./gradlew :shared:core:konsist:desktopTest --console=plain
```

При запуске всех desktop-тестов командой `./gradlew desktopTest` эти проверки выполняются вместе с остальными. HTML-отчёт доступен в `shared/core/konsist/build/reports/tests/desktopTest/index.html`.

Правила недельного планирования и этапы разработки описаны в [спецификации](PRODUCT_SPEC.md). Дизайн интерфейса, токены и экраны — в [design/DESIGN.md](design/DESIGN.md).

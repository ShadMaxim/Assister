# Assister

Приложение для недельного планирования на Kotlin и Compose Multiplatform. Интерфейс начинается в `composeApp/src/commonMain`, точка запуска для macOS находится в `composeApp/src/desktopMain`.

## Запуск на macOS

Установите JDK 21. Gradle Wrapper загрузит зависимости при первой сборке.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./gradlew :composeApp:run
```

Чтобы собрать локальное приложение `.app`, запустите `./gradlew :composeApp:createDistributable`. Gradle сохранит его в `composeApp/build/compose/binaries/main/app/`.

Правила недельного планирования и этапы разработки описаны в [спецификации](PRODUCT_SPEC.md). Дизайн интерфейса, токены и экраны — в [design/DESIGN.md](design/DESIGN.md).

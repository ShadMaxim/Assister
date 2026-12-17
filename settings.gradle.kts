pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "Assister"

// Модули подключаются типобезопасно: implementation(projects.shared.core.ui).
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":apps:desktop")
include(":apps:android")

include(":shared:core:coroutines")
include(":shared:core:auth")
include(":shared:core:database")
include(":shared:core:konsist")
include(":shared:core:decompose")
include(":shared:core:di")
include(":shared:core:time")
include(":shared:core:resources")
include(":shared:core:ui")
include(":shared:core:speech:api")
include(":shared:core:speech:impl")
include(":shared:core:platform:api")
include(":shared:core:platform:impl")
include(":shared:core:files:api")
include(":shared:core:files:impl")
include(":shared:core:system:api")
include(":shared:core:system:impl")
include(":shared:core:startup")
include(":shared:core:render")

include(":shared:domain:api")
include(":shared:domain:impl")

include(":shared:data:board")
include(":shared:data:prototype")
include(":shared:data:trello")

include(":shared:feature:root:api")
include(":shared:feature:root:impl")
include(":shared:feature:root:ui-desktop")
include(":shared:feature:root:ui-mobile")
include(":shared:feature:root:ui-shared")

include(":shared:feature:board:api")
include(":shared:feature:board:impl")
include(":shared:feature:board:ui-desktop")
include(":shared:feature:board:ui-mobile")
include(":shared:feature:board:ui-shared")

include(":shared:feature:week:api")
include(":shared:feature:week:impl")
include(":shared:feature:week:ui-desktop")
include(":shared:feature:week:ui-mobile")
include(":shared:feature:week:ui-shared")

include(":shared:feature:inbox:api")
include(":shared:feature:inbox:impl")
include(":shared:feature:inbox:ui-desktop")
include(":shared:feature:inbox:ui-mobile")
include(":shared:feature:inbox:ui-shared")

include(":shared:feature:quickadd:api")
include(":shared:feature:quickadd:impl")
include(":shared:feature:quickadd:ui-desktop")
include(":shared:feature:quickadd:ui-mobile")
include(":shared:feature:quickadd:ui-shared")

include(":shared:feature:search:api")
include(":shared:feature:search:impl")
include(":shared:feature:search:ui-desktop")
include(":shared:feature:search:ui-mobile")
include(":shared:feature:search:ui-shared")

include(":shared:feature:settings:api")
include(":shared:feature:settings:impl")
include(":shared:feature:settings:ui-shared")
include(":shared:feature:settings:ui-desktop")
include(":shared:feature:settings:ui-mobile")

include(":shared:feature:voice:api")
include(":shared:feature:sync:api")
include(":shared:feature:voice:impl")
include(":shared:feature:sync:impl")
include(":shared:feature:voice:ui-shared")
include(":shared:feature:voice:ui-desktop")
include(":shared:feature:sync:ui-desktop")
include(":shared:feature:sync:ui-mobile")
include(":shared:feature:voice:ui-mobile")

include(":shared:feature:weekarchive:api")
include(":shared:feature:weekarchive:impl")
include(":shared:feature:weekarchive:ui-shared")
include(":shared:feature:weekarchive:ui-desktop")
include(":shared:feature:weekarchive:ui-mobile")

// IOS02. До подключения Kotlin/Native в IOS05 проверяем границы модулей отдельно.
if (providers.gradleProperty("assister.ios").orNull == "true") {
    include(":shared:feature:board:ui-ios")
    include(":shared:feature:inbox:ui-ios")
    include(":shared:feature:quickadd:ui-ios")
    include(":shared:feature:root:ui-ios")
    include(":shared:feature:search:ui-ios")
    include(":shared:feature:settings:ui-ios")
    include(":shared:feature:sync:ui-ios")
    include(":shared:feature:voice:ui-ios")
    include(":shared:feature:week:ui-ios")
    include(":shared:feature:weekarchive:ui-ios")
}

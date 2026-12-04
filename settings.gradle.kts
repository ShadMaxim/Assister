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
include(":shared:core:database")
include(":shared:core:decompose")
include(":shared:core:di")
include(":shared:core:time")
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

include(":shared:feature:root:api")
include(":shared:feature:root:impl")
include(":shared:feature:root:ui")

include(":shared:feature:board:api")
include(":shared:feature:board:impl")
include(":shared:feature:board:ui")

include(":shared:feature:week:api")
include(":shared:feature:week:impl")
include(":shared:feature:week:ui")

include(":shared:feature:inbox:api")
include(":shared:feature:inbox:impl")
include(":shared:feature:inbox:ui")

include(":shared:feature:quickadd:api")
include(":shared:feature:quickadd:impl")
include(":shared:feature:quickadd:ui")

include(":shared:feature:search:api")
include(":shared:feature:search:impl")
include(":shared:feature:search:ui")

include(":shared:feature:settings:api")
include(":shared:feature:settings:impl")
include(":shared:feature:settings:ui")

include(":shared:feature:voice:api")
include(":shared:feature:voice:impl")
include(":shared:feature:voice:ui")

include(":shared:feature:weekarchive:api")
include(":shared:feature:weekarchive:impl")
include(":shared:feature:weekarchive:ui")

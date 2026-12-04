plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

// Перенос базы первого прототипа существует только на desktop: код в desktopMain, Android модуль не подключает.
kotlin {
    sourceSets {
        named("desktopMain") {
            dependencies {
                implementation(projects.shared.data.board)
                implementation(projects.shared.core.database)
                implementation(projects.shared.core.startup)
                implementation(projects.shared.core.platform.api)
                // Только чтение базы первого прототипа для переноса данных.
                implementation(libs.sqlite.jdbc)
            }
        }
        named("desktopTest") {
            dependencies {
                implementation(projects.shared.domain.api)
                implementation(libs.coroutines.test)
            }
        }
    }
}

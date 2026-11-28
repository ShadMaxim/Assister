plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        all {
            languageSettings.optIn("kotlin.uuid.ExperimentalUuidApi")
        }
        commonMain.dependencies {
            implementation(project(":shared:domain:api"))
            implementation(project(":shared:core:database"))
            implementation(project(":shared:core:coroutines"))
            implementation(project(":shared:core:time"))
        }
        named("desktopMain") {
            dependencies {
                // Только чтение базы первого прототипа для переноса данных.
                implementation(libs.sqlite.jdbc)
            }
        }
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
            }
        }
    }
}

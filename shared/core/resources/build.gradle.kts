plugins {
    alias(libs.plugins.assister.kmp.compose)
}

kotlin {
    android {
        androidResources.enable = true
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.compose.components.resources)
        }
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.core)
            }
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "app.assister.core.resources"
}

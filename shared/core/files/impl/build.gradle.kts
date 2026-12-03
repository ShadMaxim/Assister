plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.shared.core.files.api)
            implementation(projects.shared.core.coroutines)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
        }
        desktopTest.dependencies {
            implementation(libs.coroutines.test)
        }
    }
}

plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.inbox.api)
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) }
    }
}

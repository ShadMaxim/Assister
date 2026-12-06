plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.settings.api)
            implementation(projects.shared.feature.settings.uiShared)
        }
    }
}

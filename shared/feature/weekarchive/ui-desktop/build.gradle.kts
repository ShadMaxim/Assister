plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.weekarchive.api)
            implementation(projects.shared.feature.weekarchive.uiShared)
        }
    }
}

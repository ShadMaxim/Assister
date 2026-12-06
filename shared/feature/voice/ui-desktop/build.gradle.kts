plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.voice.api)
            implementation(projects.shared.feature.voice.uiShared)
        }
    }
}

plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.quickadd.api)
            implementation(projects.shared.feature.quickadd.uiShared)
        }
    }
}

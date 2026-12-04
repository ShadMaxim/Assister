plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.week.api)
            implementation(projects.shared.feature.week.uiShared)
        }
    }
}

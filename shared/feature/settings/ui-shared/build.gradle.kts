plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.core.auth)
            implementation(projects.shared.feature.settings.api)
        }
    }
}

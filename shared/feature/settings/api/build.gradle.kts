plugins {
    alias(libs.plugins.assister.feature.api)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.shared.core.auth)
        }
    }
}

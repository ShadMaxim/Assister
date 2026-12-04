plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.ui.backhandler)
            implementation(projects.shared.feature.inbox.api)
            implementation(projects.shared.feature.inbox.uiShared)
        }
    }
}

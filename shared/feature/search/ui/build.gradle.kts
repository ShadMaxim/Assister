plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.search.api)
            implementation(projects.shared.feature.board.api)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
        }
    }
}

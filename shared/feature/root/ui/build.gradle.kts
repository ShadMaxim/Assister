plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.root.api)
            implementation(projects.shared.feature.board.ui)
            implementation(projects.shared.feature.week.ui)
            implementation(projects.shared.feature.inbox.ui)
            implementation(projects.shared.feature.quickadd.ui)
            implementation(projects.shared.feature.search.ui)
            implementation(projects.shared.feature.settings.ui)
            implementation(projects.shared.feature.voice.ui)
            implementation(projects.shared.feature.weekarchive.ui)
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) }
    }
}

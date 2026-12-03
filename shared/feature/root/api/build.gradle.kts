plugins {
    alias(libs.plugins.assister.feature.api)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.shared.feature.board.api)
            api(projects.shared.feature.week.api)
            api(projects.shared.feature.inbox.api)
            api(projects.shared.feature.quickadd.api)
        }
    }
}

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
            api(projects.shared.feature.search.api)
            api(projects.shared.feature.settings.api)
            api(projects.shared.feature.voice.api)
            api(projects.shared.feature.sync.api)
            api(projects.shared.feature.weekarchive.api)
        }
    }
}

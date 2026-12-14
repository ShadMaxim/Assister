plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.root.api)
            implementation(projects.shared.feature.root.uiShared)
        }
        named("desktopTest") {
            dependencies {
                implementation(projects.shared.feature.board.uiShared)
                implementation(projects.shared.feature.board.uiDesktop)
                implementation(projects.shared.feature.week.uiDesktop)
                implementation(projects.shared.feature.inbox.uiDesktop)
                implementation(projects.shared.feature.search.uiDesktop)
                implementation(projects.shared.feature.settings.uiDesktop)
                implementation(projects.shared.feature.settings.uiShared)
                implementation(projects.shared.feature.sync.uiDesktop)
                implementation(projects.shared.feature.voice.uiDesktop)
                implementation(projects.shared.feature.weekarchive.uiDesktop)
            }
        }
    }
}

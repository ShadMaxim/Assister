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
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("assister.renderDir", layout.buildDirectory.dir("screen-preview").get().asFile.absolutePath)
}

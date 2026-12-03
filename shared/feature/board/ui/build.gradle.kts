plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.core.time)
            implementation(projects.shared.feature.board.api)
            implementation(projects.shared.domain.api)
            implementation(libs.kotlinx.datetime)
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) }
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("assister.renderDir", layout.buildDirectory.dir("screen-preview").get().asFile.absolutePath)
}

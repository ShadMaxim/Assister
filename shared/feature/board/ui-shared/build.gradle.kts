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
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
            }
        }
    }
}

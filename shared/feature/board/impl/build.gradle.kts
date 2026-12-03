plugins {
    alias(libs.plugins.assister.feature.impl)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.board.api)
            implementation(projects.shared.core.time)
        }
    }
}

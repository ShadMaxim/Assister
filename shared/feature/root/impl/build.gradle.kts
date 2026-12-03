plugins {
    alias(libs.plugins.assister.feature.impl)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonTest.dependencies {
            implementation(projects.shared.domain.impl)
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
            implementation(projects.shared.core.time)
            implementation(projects.shared.core.speech)
            implementation(projects.shared.feature.root.api)
            implementation(projects.shared.feature.board.api)
            implementation(projects.shared.feature.week.api)
            implementation(projects.shared.feature.inbox.api)
            implementation(projects.shared.feature.quickadd.api)
        }
    }
}

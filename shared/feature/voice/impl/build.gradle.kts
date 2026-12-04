plugins {
    alias(libs.plugins.assister.feature.impl)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.voice.api)
            implementation(projects.shared.core.time)
            implementation(projects.shared.core.speech.api)
        }
        commonTest.dependencies {
            implementation(projects.shared.domain.impl)
        }
    }
}

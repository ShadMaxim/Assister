plugins {
    alias(libs.plugins.assister.feature.impl)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.feature.settings.api)
            implementation(projects.shared.core.time)
            implementation(projects.shared.core.auth)
            implementation(projects.shared.core.speech.api)
            implementation(projects.shared.core.files.api)
            implementation(projects.shared.core.system.api)
        }
    }
}

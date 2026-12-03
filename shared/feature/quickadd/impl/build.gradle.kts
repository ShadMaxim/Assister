plugins {
    alias(libs.plugins.assister.feature.impl)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.core.time)
            implementation(projects.shared.feature.quickadd.api)
        }
    }
}

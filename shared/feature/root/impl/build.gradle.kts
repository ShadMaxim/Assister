plugins {
    alias(libs.plugins.assister.feature.impl)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
            implementation(projects.shared.feature.root.api)
        }
    }
}

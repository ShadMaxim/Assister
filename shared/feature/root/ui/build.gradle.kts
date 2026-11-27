plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:feature:root:api"))
            implementation(project(":shared:feature:board:ui"))
        }
    }
}

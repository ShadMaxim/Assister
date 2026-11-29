plugins {
    alias(libs.plugins.assister.feature.impl)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:feature:board:api"))
            implementation(project(":shared:core:time"))
        }
    }
}

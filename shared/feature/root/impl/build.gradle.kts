plugins {
    alias(libs.plugins.assister.feature.impl)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonTest.dependencies {
            implementation(project(":shared:domain:impl"))
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
            implementation(project(":shared:core:time"))
            implementation(project(":shared:core:speech"))
            implementation(project(":shared:feature:root:api"))
            implementation(project(":shared:feature:board:api"))
            implementation(project(":shared:feature:week:api"))
            implementation(project(":shared:feature:inbox:api"))
            implementation(project(":shared:feature:quickadd:api"))
        }
    }
}

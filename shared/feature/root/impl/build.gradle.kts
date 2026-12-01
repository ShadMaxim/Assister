plugins {
    alias(libs.plugins.assister.feature.impl)
}

kotlin {
    sourceSets {
        commonTest.dependencies {
            implementation(project(":shared:domain:impl"))
        }
        commonMain.dependencies {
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

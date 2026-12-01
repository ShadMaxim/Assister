plugins {
    alias(libs.plugins.assister.feature.impl)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:core:time"))
            implementation(project(":shared:feature:root:api"))
            implementation(project(":shared:feature:board:api"))
            implementation(project(":shared:feature:week:api"))
            implementation(project(":shared:feature:inbox:api"))
            implementation(project(":shared:feature:quickadd:api"))
        }
    }
}

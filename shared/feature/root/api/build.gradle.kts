plugins {
    alias(libs.plugins.assister.feature.api)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":shared:feature:board:api"))
            api(project(":shared:feature:week:api"))
            api(project(":shared:feature:inbox:api"))
            api(project(":shared:feature:quickadd:api"))
        }
    }
}

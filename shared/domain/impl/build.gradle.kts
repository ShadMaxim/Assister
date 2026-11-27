plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:domain:api"))
            implementation(project(":shared:core:time"))
        }
    }
}

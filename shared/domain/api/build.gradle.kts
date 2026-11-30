plugins {
    alias(libs.plugins.assister.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.coroutines.core)
            api(libs.kotlinx.datetime)
            api(project(":shared:core:time"))
        }
    }
}

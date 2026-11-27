plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.mvikotlin)
            implementation(libs.mvikotlin.main)
        }
    }
}

plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.coroutines.test)
        }
    }
}

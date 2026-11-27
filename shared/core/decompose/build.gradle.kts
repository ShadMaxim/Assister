plugins {
    alias(libs.plugins.assister.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":shared:core:coroutines"))
            api(libs.decompose)
            api(libs.essenty.lifecycle.coroutines)
            api(libs.mvikotlin)
            api(libs.mvikotlin.coroutines)
        }
    }
}

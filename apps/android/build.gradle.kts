plugins {
    // AGP 9 компилирует Kotlin сам: отдельный плагин kotlin-android не нужен.
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.assister.metro)
}

android {
    namespace = "app.assister.android"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "app.assister.android"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"
    }
    buildFeatures { compose = true }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.coroutines.android)
    implementation(libs.decompose)
    implementation(libs.decompose.compose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)

    implementation(project(":shared:core:coroutines"))
    implementation(project(":shared:core:database"))
    implementation(project(":shared:core:decompose"))
    implementation(project(":shared:core:di"))
    implementation(project(":shared:core:time"))
    implementation(project(":shared:core:ui"))
    implementation(project(":shared:core:speech"))
    implementation(project(":shared:domain:api"))
    implementation(project(":shared:domain:impl"))
    implementation(project(":shared:data:board"))
    implementation(project(":shared:feature:root:api"))
    implementation(project(":shared:feature:root:impl"))
    implementation(project(":shared:feature:root:ui"))
    implementation(project(":shared:feature:board:api"))
    implementation(project(":shared:feature:board:impl"))
    implementation(project(":shared:feature:board:ui"))
    implementation(project(":shared:feature:week:api"))
    implementation(project(":shared:feature:week:impl"))
    implementation(project(":shared:feature:week:ui"))
    implementation(project(":shared:feature:inbox:impl"))
    implementation(project(":shared:feature:quickadd:impl"))
    implementation(project(":shared:feature:quickadd:ui"))
}

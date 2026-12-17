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
    // Отдельный пакет для проверок на эмуляторе: рабочее приложение не заменяется.
    if (providers.gradleProperty("assisterIsolatedTest").orNull == "true") {
        buildTypes.getByName("debug") { applicationIdSuffix = ".h06test" }
        sourceSets.getByName("debug") {
            kotlin.directories.add("src/h06Test/kotlin")
            manifest.srcFile("src/h06Test/AndroidManifest.xml")
        }
    }
    buildFeatures { compose = true }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.coroutines.android)
    implementation(libs.decompose)
    implementation(libs.decompose.compose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)

    implementation(projects.shared.core.coroutines)
    implementation(projects.shared.core.auth)
    implementation(projects.shared.core.database)
    implementation(projects.shared.core.decompose)
    implementation(projects.shared.core.di)
    implementation(projects.shared.core.time)
    implementation(projects.shared.core.ui)
    if (providers.gradleProperty("assisterIsolatedTest").orNull == "true") {
        debugImplementation(projects.shared.core.resources)
    }
    implementation(projects.shared.core.speech.impl)
    implementation(projects.shared.core.platform.impl)
    implementation(projects.shared.core.files.impl)
    implementation(projects.shared.core.system.impl)
    implementation(projects.shared.core.startup)
    implementation(projects.shared.domain.api)
    implementation(projects.shared.domain.impl)
    implementation(projects.shared.data.board)
    implementation(projects.shared.feature.root.api)
    implementation(projects.shared.feature.root.impl)
    implementation(projects.shared.feature.board.api)
    implementation(projects.shared.feature.board.impl)
    implementation(projects.shared.feature.week.api)
    implementation(projects.shared.feature.week.impl)
    implementation(projects.shared.feature.inbox.impl)
    implementation(projects.shared.feature.quickadd.impl)
    implementation(projects.shared.feature.search.impl)
    implementation(projects.shared.feature.settings.api)
    implementation(projects.shared.feature.settings.uiShared)
    implementation(projects.shared.feature.settings.impl)
    implementation(projects.shared.feature.voice.impl)
    implementation(projects.shared.feature.sync.impl)
    implementation(projects.shared.feature.sync.uiMobile)
    implementation(projects.shared.feature.weekarchive.impl)
    implementation(projects.shared.feature.root.uiMobile)
    implementation(projects.shared.feature.board.uiMobile)
    implementation(projects.shared.feature.week.uiMobile)
    implementation(projects.shared.feature.inbox.uiMobile)
    implementation(projects.shared.feature.quickadd.uiMobile)
    implementation(projects.shared.feature.search.uiMobile)
    implementation(projects.shared.feature.settings.uiMobile)
    implementation(projects.shared.feature.voice.uiMobile)
    implementation(projects.shared.feature.weekarchive.uiMobile)
    implementation(projects.shared.feature.root.uiShared)
    implementation(projects.shared.feature.board.uiShared)
    implementation(projects.shared.feature.week.uiShared)
    implementation(projects.shared.feature.inbox.uiShared)
    implementation(projects.shared.feature.quickadd.uiShared)
    implementation(projects.shared.feature.search.uiShared)
}

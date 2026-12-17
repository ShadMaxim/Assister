import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.assister.desktop.application)
}

kotlin {
    sourceSets {
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.jna)
            }
        }
        named("desktopMain") {
            dependencies {
                runtimeOnly(libs.coroutines.swing)
                implementation(libs.decompose)
                implementation(libs.decompose.compose)

                implementation(projects.shared.core.coroutines)
                implementation(projects.shared.core.auth)
                implementation(projects.shared.core.database)
                implementation(projects.shared.core.decompose)
                implementation(projects.shared.core.di)
                implementation(projects.shared.core.time)
                implementation(projects.shared.core.ui)
                implementation(projects.shared.core.speech.impl)
                implementation(projects.shared.core.platform.impl)
                implementation(projects.shared.core.files.impl)
                implementation(projects.shared.core.system.impl)
                implementation(projects.shared.core.startup)
                implementation(projects.shared.domain.api)
                implementation(projects.shared.domain.impl)
                implementation(projects.shared.data.board)
                implementation(projects.shared.data.prototype)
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
                implementation(projects.shared.feature.sync.api)
                implementation(projects.shared.feature.sync.impl)
                implementation(projects.shared.feature.weekarchive.impl)
                implementation(projects.shared.feature.root.uiDesktop)
                implementation(projects.shared.feature.board.uiDesktop)
                implementation(projects.shared.feature.week.uiDesktop)
                implementation(projects.shared.feature.inbox.uiDesktop)
                implementation(projects.shared.feature.quickadd.uiDesktop)
                implementation(projects.shared.feature.search.uiDesktop)
                implementation(projects.shared.feature.settings.uiDesktop)
                implementation(projects.shared.feature.voice.uiDesktop)
                implementation(projects.shared.feature.sync.uiDesktop)
                implementation(projects.shared.feature.weekarchive.uiDesktop)
                implementation(projects.shared.feature.root.uiShared)
                implementation(projects.shared.feature.board.uiShared)
                implementation(projects.shared.feature.week.uiShared)
                implementation(projects.shared.feature.inbox.uiShared)
                implementation(projects.shared.feature.quickadd.uiShared)
                implementation(projects.shared.feature.search.uiShared)
            }
        }
    }
}

compose.desktop {
    application {
        providers.environmentVariable("JAVA_HOME").orNull?.let { javaHome = it }
        from(kotlin.targets["desktop"])
        mainClass = "app.assister.desktop.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "Ritm"
            packageVersion = "1.0.0"

            macOS {
                bundleID = "app.assister.desktop"
                iconFile.set(project.file("icons/Ritm.icns"))
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSMicrophoneUsageDescription</key><string>Микрофон нужен для голосовых команд Ritm.</string>
                        <key>NSSpeechRecognitionUsageDescription</key><string>Распознавание речи нужно для голосовых команд Ritm.</string>
                    """
                }
            }

            windows {
                iconFile.set(project.file("icons/Ritm.ico"))
                perUserInstall = true
                upgradeUuid = "B2DAF712-8B62-4E4B-8E33-27DD8901A5DD"
            }
        }
    }
}


// Отладочная точка входа и её зависимости находятся только в desktopTest.
tasks.register<JavaExec>("runWeekDebug") {
    group = "application"
    description = "Запускает отладку границы недели с отдельным профилем: -Pprofile=<папка> или новая временная папка"
    dependsOn("desktopTestClasses")
    classpath = files(
        kotlin.targets.getByName("desktop").compilations.getByName("test").output.allOutputs,
        kotlin.targets.getByName("desktop").compilations.getByName("test").runtimeDependencyFiles,
    )
    mainClass.set("app.assister.desktop.WeekDebugMainKt")
    providers.gradleProperty("profile").orNull?.let { systemProperty("assister.debugProfile", file(it).absolutePath) }
}

tasks.register<JavaExec>("runDesktopDebug") {
    group = "application"
    description = "Запускает desktop-приложение с изолированным профилем: -Pprofile=<папка>"
    dependsOn("desktopTestClasses")
    classpath = files(
        kotlin.targets.getByName("desktop").compilations.getByName("test").output.allOutputs,
        kotlin.targets.getByName("desktop").compilations.getByName("test").runtimeDependencyFiles,
    )
    mainClass.set("app.assister.desktop.DesktopDebugMainKt")
    providers.gradleProperty("profile").orNull?.let { systemProperty("user.home", file(it).absolutePath) }
}

val loginItemBridgeDirectory = layout.buildDirectory.dir("generated/login-item-bridge")
val loginItemBridge = loginItemBridgeDirectory.map { it.file("liblogin-item-bridge.dylib") }
val compileLoginItemBridge = tasks.register<Exec>("compileLoginItemBridge") {
    // Исходник лежит рядом с Kotlin-классом моста в :shared:core:system:impl; пакет .app собирает приложение.
    val source = rootProject.layout.projectDirectory.file("shared/core/system/impl/native/macos/LoginItemBridge.m")
    val notifications = source.asFile.resolveSibling("DeadlineNotifications.m")
    inputs.files(source, notifications)
    outputs.file(loginItemBridge)
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    doFirst { loginItemBridge.get().asFile.parentFile.mkdirs() }
    commandLine(
        "clang", "-dynamiclib", "-fobjc-arc", source.asFile.absolutePath, notifications.absolutePath,
        "-framework", "UserNotifications",
        "-framework", "Foundation", "-framework", "ServiceManagement",
        "-I${System.getenv("JAVA_HOME") ?: System.getProperty("java.home")}/include",
        "-I${System.getenv("JAVA_HOME") ?: System.getProperty("java.home")}/include/darwin",
        "-o", loginItemBridge.get().asFile.absolutePath,
    )
}

/** JNI-библиотека выполняется в процессе главного приложения, поэтому SMAppService видит его bundle. */
val installLoginItemBridge = tasks.register<Copy>("installLoginItemBridge") {
    dependsOn(compileLoginItemBridge)
    from(loginItemBridge)
    into(layout.buildDirectory.dir("compose/binaries/main/app/Ritm.app/Contents/MacOS"))
}

val signLoginItemBridge = tasks.register<Exec>("signLoginItemBridge") {
    dependsOn(installLoginItemBridge)
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    val app = layout.buildDirectory.dir("compose/binaries/main/app/Ritm.app")
    commandLine("codesign", "--force", "--sign", "-", app.get().asFile.absolutePath)
}

tasks.matching { it.name == "createDistributable" }.configureEach {
    finalizedBy(signLoginItemBridge)
}

tasks.matching { it.name in setOf("packageDmg", "packageDistributionForCurrentOS") }.configureEach {
    dependsOn("createDistributable")
    // packageDmg reads the app-image after the login-item bridge is copied and signed.
    // Keep that ordering explicit for Gradle's task validation.
    dependsOn(signLoginItemBridge)
}

// Ручная проверка настоящих окон и переключения профилей с временными данными.
tasks.register<JavaExec>("runProfileWindowCheck") {
    group = "verification"
    dependsOn("desktopTestClasses")
    classpath = files(
        kotlin.targets.getByName("desktop").compilations.getByName("test").output.allOutputs,
        kotlin.targets.getByName("desktop").compilations.getByName("test").runtimeDependencyFiles,
    )
    mainClass.set("app.assister.desktop.ProfileWindowDebugMainKt")
}

// Ручной вход: отдельный временный профиль, системные настройки пользователя не меняются.
tasks.register<JavaExec>("runAccountDebug") {
    group = "verification"
    dependsOn("desktopTestClasses")
    classpath = files(
        kotlin.targets.getByName("desktop").compilations.getByName("test").output.allOutputs,
        kotlin.targets.getByName("desktop").compilations.getByName("test").runtimeDependencyFiles,
    )
    mainClass.set("app.assister.desktop.AccountDebugMainKt")
    systemProperty("assister.testGoogle", providers.gradleProperty("assisterTestGoogle").orNull ?: "false")
    systemProperty("assister.testEmailCode", providers.gradleProperty("assisterTestEmailCode").orNull ?: "false")
}

// Тест настоящих окон и профилей с искусственной сессией и изолированным каталогом.
tasks.register<JavaExec>("runAuthProfileCheck") {
    group = "verification"
    dependsOn("desktopTestClasses")
    classpath = files(
        kotlin.targets.getByName("desktop").compilations.getByName("test").output.allOutputs,
        kotlin.targets.getByName("desktop").compilations.getByName("test").runtimeDependencyFiles,
    )
    mainClass.set("app.assister.desktop.AuthProfileCheckMainKt")
}

// Реальный вход и перезапуск с отдельной временной связкой Keychain и базой.
tasks.register<JavaExec>("runAccountPersistenceCheck") {
    group = "verification"
    dependsOn("desktopTestClasses")
    classpath = files(
        kotlin.targets.getByName("desktop").compilations.getByName("test").output.allOutputs,
        kotlin.targets.getByName("desktop").compilations.getByName("test").runtimeDependencyFiles,
    )
    mainClass.set("app.assister.desktop.AccountPersistenceCheckMainKt")
    providers.gradleProperty("h06Fake").orNull?.let { args(it) }
}

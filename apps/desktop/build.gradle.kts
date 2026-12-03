import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    alias(libs.plugins.assister.kmp.compose)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
            }
        }
        named("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.jna)
                implementation(libs.jna.platform)
                runtimeOnly(libs.coroutines.swing)
                implementation(libs.decompose)
                implementation(libs.decompose.compose)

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
        }
    }
}

compose.desktop {
    application {
        from(kotlin.targets["desktop"])
        mainClass = "app.assister.desktop.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "Assister"
            packageVersion = "1.0.0"

            macOS {
                bundleID = "app.assister.desktop"
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSMicrophoneUsageDescription</key><string>Микрофон нужен для голосовых команд Assister.</string>
                        <key>NSSpeechRecognitionUsageDescription</key><string>Распознавание речи нужно для голосовых команд Assister.</string>
                    """
                }
            }

            windows {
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
    mainClass.set("app.assister.desktop.MainKt")
    providers.gradleProperty("profile").orNull?.let { systemProperty("user.home", file(it).absolutePath) }
}

val hotKeyHelperDirectory = layout.buildDirectory.dir("generated/hotkey-helper")
val hotKeyHelper = hotKeyHelperDirectory.map { it.file("hotkey-helper") }
val compileHotKeyHelper = tasks.register<Exec>("compileHotKeyHelper") {
    val source = layout.projectDirectory.file("src/macosMain/swift/HotKeyHelper.swift")
    inputs.file(source)
    outputs.file(hotKeyHelper)
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    doFirst { hotKeyHelper.get().asFile.parentFile.mkdirs() }
    commandLine("swiftc", source.asFile.absolutePath, "-o", hotKeyHelper.get().asFile.absolutePath)
}

tasks.named<ProcessResources>("desktopProcessResources") {
    dependsOn(compileHotKeyHelper)
    from(hotKeyHelperDirectory) { into("assister/hotkey") }
}

val loginItemBridgeDirectory = layout.buildDirectory.dir("generated/login-item-bridge")
val loginItemBridge = loginItemBridgeDirectory.map { it.file("liblogin-item-bridge.dylib") }
val compileLoginItemBridge = tasks.register<Exec>("compileLoginItemBridge") {
    val source = layout.projectDirectory.file("src/macosMain/objectivec/LoginItemBridge.m")
    inputs.file(source)
    outputs.file(loginItemBridge)
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    doFirst { loginItemBridge.get().asFile.parentFile.mkdirs() }
    commandLine(
        "clang", "-dynamiclib", source.asFile.absolutePath,
        "-framework", "Foundation", "-framework", "ServiceManagement",
        "-I${System.getProperty("java.home")}/include",
        "-I${System.getProperty("java.home")}/include/darwin",
        "-o", loginItemBridge.get().asFile.absolutePath,
    )
}

/** JNI-библиотека выполняется в процессе главного приложения, поэтому SMAppService видит его bundle. */
val installLoginItemBridge = tasks.register<Copy>("installLoginItemBridge") {
    dependsOn(compileLoginItemBridge)
    from(loginItemBridge)
    into(layout.buildDirectory.dir("compose/binaries/main/app/Assister.app/Contents/MacOS"))
}

val signLoginItemBridge = tasks.register<Exec>("signLoginItemBridge") {
    dependsOn(installLoginItemBridge)
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    val app = layout.buildDirectory.dir("compose/binaries/main/app/Assister.app")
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

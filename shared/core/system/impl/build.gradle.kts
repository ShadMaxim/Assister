import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.shared.core.system.api)
            implementation(projects.shared.core.platform.api)
            implementation(projects.shared.core.coroutines)
        }
        desktopMain.dependencies {
            implementation(libs.jna)
            implementation(libs.jna.platform)
        }
        desktopTest.dependencies {
            implementation(libs.coroutines.test)
        }
    }
}

// Помощник глобального сочетания и значка в строке меню macOS: попадает в ресурсы jar и запускается отдельным процессом.
val hotKeyHelperDirectory = layout.buildDirectory.dir("generated/hotkey-helper")
val hotKeyHelper = hotKeyHelperDirectory.map { it.file("hotkey-helper") }
val compileHotKeyHelper = tasks.register<Exec>("compileHotKeyHelper") {
    val source = layout.projectDirectory.file("native/macos/HotKeyHelper.swift")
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

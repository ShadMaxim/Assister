plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.shared.core.speech.api)
            implementation(projects.shared.core.platform.api)
            implementation(projects.shared.core.coroutines)
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) }
        desktopMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        desktopTest.dependencies { implementation(libs.coroutines.test) }
    }
}

val helperDirectory = layout.buildDirectory.dir("generated/speech-helper")
val helperApp = helperDirectory.map { it.dir("AssisterSpeech.app") }
val helperExecutable = helperApp.map { it.file("Contents/MacOS/speech-helper") }
val compileSpeechHelper = tasks.register<Exec>("compileSpeechHelper") {
    val source = layout.projectDirectory.file("native/macos/SpeechHelper.swift")
    val plist = layout.projectDirectory.file("native/macos/Info.plist")
    inputs.files(source, plist)
    outputs.file(helperExecutable)
    outputs.file(helperApp.map { it.file("Contents/Info.plist") })
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    doFirst {
        helperExecutable.get().asFile.parentFile.mkdirs()
        plist.asFile.copyTo(helperApp.get().file("Contents/Info.plist").asFile, overwrite = true)
    }
    commandLine("swiftc", source.asFile.absolutePath, "-o", helperExecutable.get().asFile.absolutePath)
}
val signSpeechHelper = tasks.register<Exec>("signSpeechHelper") {
    val entitlements = layout.projectDirectory.file("native/macos/entitlements.plist")
    dependsOn(compileSpeechHelper)
    inputs.files(helperExecutable, helperApp.map { it.file("Contents/Info.plist") }, entitlements)
    outputs.file(helperApp.map { it.file("Contents/_CodeSignature/CodeResources") })
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    commandLine("codesign", "--force", "--sign", "-", "--options", "runtime", "--entitlements", entitlements.asFile.absolutePath, helperApp.get().asFile.absolutePath)
}

tasks.named<ProcessResources>("desktopProcessResources") {
    dependsOn(signSpeechHelper)
    from(helperDirectory) { into("assister/speech") }
}

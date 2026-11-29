import org.jetbrains.compose.desktop.application.dsl.TargetFormat
plugins {
    kotlin("multiplatform") version "2.4.21"
    id("org.jetbrains.compose") version "1.12.2"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}
repositories { google(); mavenCentral() }
kotlin {
    jvm("desktop")
    sourceSets.named("desktopMain") { dependencies { implementation(compose.desktop.currentOs) } }
}
compose.desktop.application {
    from(kotlin.targets["desktop"])
    mainClass = "MainKt"
    nativeDistributions {
        targetFormats(TargetFormat.Dmg)
        packageName = "AssisterComposeProbe"
        packageVersion = "1.0.0"
        macOS {
            bundleID = "app.assister.composepermissions"
            infoPlist { extraKeysRawXml = """
                <key>NSMicrophoneUsageDescription</key><string>Проверка микрофона Assister.</string>
                <key>NSSpeechRecognitionUsageDescription</key><string>Проверка распознавания речи Assister.</string>
            """ }
        }
    }
}

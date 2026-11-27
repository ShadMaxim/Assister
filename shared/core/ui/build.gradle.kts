plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm("desktop")
    jvmToolchain(21)

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.foundation)
            api(libs.compose.material3)
            api(libs.compose.runtime)
            api(libs.compose.ui)
            implementation(libs.compose.components.resources)
        }

        named("desktopTest") {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.serialization.json)
                implementation(compose.desktop.currentOs)
            }
        }
    }
}

compose.resources {
    packageOfResClass = "app.assister.core.ui.resources"
}

tasks.withType<Test>().configureEach {
    val tokens = rootProject.layout.projectDirectory.file("design/tokens.json")
    inputs.file(tokens)
    systemProperty("assister.tokens", tokens.asFile.absolutePath)
    systemProperty("assister.renderDir", layout.buildDirectory.dir("theme-preview").get().asFile.absolutePath)
}

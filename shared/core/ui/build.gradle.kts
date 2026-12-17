plugins {
    alias(libs.plugins.assister.kmp.compose)
}

kotlin {
    android {
        androidResources.enable = true
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.compose.foundation)
            api(libs.compose.material3)
            api(libs.compose.runtime)
            api(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(projects.shared.core.resources)
            implementation(projects.shared.core.time)
        }

        named("desktopTest") {
            dependencies {
                implementation(libs.kotlinx.serialization.json)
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

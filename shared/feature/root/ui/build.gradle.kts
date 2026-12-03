plugins {
    alias(libs.plugins.assister.feature.ui)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:feature:root:api"))
            implementation(project(":shared:feature:board:ui"))
            implementation(project(":shared:feature:week:ui"))
            implementation(project(":shared:feature:inbox:ui"))
            implementation(project(":shared:feature:quickadd:ui"))
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("assister.renderDir", layout.buildDirectory.dir("screen-preview").get().asFile.absolutePath)
}

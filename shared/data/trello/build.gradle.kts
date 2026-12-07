plugins {
    alias(libs.plugins.assister.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
            implementation(projects.shared.core.database)
            implementation(projects.shared.data.board)
        }
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
                implementation(projects.shared.domain.api)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    val trelloExamples = rootProject.layout.projectDirectory.dir("testdata/trello")
    inputs.dir(trelloExamples)
    systemProperty("assister.trelloExamples", trelloExamples.asFile.absolutePath)
}

plugins {
    alias(libs.plugins.assister.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
    }
}

tasks.withType<Test>().configureEach {
    val trelloExamples = rootProject.layout.projectDirectory.dir("testdata/trello")
    inputs.dir(trelloExamples)
    systemProperty("assister.trelloExamples", trelloExamples.asFile.absolutePath)
}

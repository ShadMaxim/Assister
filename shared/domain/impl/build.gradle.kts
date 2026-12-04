plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.domain.api)
            implementation(projects.shared.core.time)
            implementation(projects.shared.core.files.api)
            implementation(projects.shared.core.platform.api)
            implementation(projects.shared.core.startup)
            implementation(projects.shared.core.coroutines)
        }

        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
                implementation(libs.kotlinx.serialization.json)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    val examples = rootProject.layout.projectDirectory.dir("testdata/week-closing")
    inputs.dir(examples)
    systemProperty("assister.weekClosingExamples", examples.asFile.absolutePath)
    val voiceCorpus = rootProject.layout.projectDirectory.file("docs/voice-corpus/corpus.json")
    inputs.file(voiceCorpus)
    systemProperty("assister.voiceCorpus", voiceCorpus.asFile.absolutePath)
}

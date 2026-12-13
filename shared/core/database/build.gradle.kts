plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    compilerOptions {
        // Room генерирует actual для expect object конструктора базы.
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.room3.runtime)
            api(libs.sqlite.bundled)
            implementation(libs.kotlinx.serialization.json)
            implementation(projects.shared.core.coroutines)
            implementation(projects.shared.core.platform.api)
        }
    }
}

dependencies {
    add("kspDesktop", libs.room3.compiler)
    add("kspAndroid", libs.room3.compiler)
}

room3 {
    // Схемы каждой версии хранятся в репозитории: по ним пишутся и проверяются миграции.
    schemaDirectory("$projectDir/schemas")
}

tasks.withType<Test>().configureEach {
    val schemas = layout.projectDirectory.dir("schemas/app.assister.core.database.AssisterDatabase")
    inputs.dir(schemas)
    systemProperty("assister.schemaDir", schemas.asFile.absolutePath)
}

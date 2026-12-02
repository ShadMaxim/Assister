plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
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
            implementation(project(":shared:core:coroutines"))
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

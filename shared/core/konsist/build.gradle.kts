plugins {
    alias(libs.plugins.assister.kmp.library)
}

// Тесты архитектуры: Konsist читает исходники всего проекта, кода у модуля нет.
kotlin {
    sourceSets {
        named("desktopTest") {
            dependencies {
                implementation(libs.konsist)
                implementation(libs.kotlin.compiler)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
    }
    // Исходники проекта — вход проверки: без этого Gradle считал бы тест актуальным после правок в других модулях.
    // Берутся только каталоги src модулей: корни shared и apps пересекаются с выходами сборки.
    val sources = rootProject.allprojects.map { it.file("src") }.filter { it.isDirectory }
    inputs.files(sources).withPropertyName("projectSources").withPathSensitivity(PathSensitivity.RELATIVE)
}

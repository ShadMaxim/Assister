plugins {
    kotlin("multiplatform") version "2.4.21"
    id("com.google.devtools.ksp") version "2.3.12"
    id("androidx.room3") version "3.0.3"
    id("dev.zacsweers.metro") version "1.4.5"
}
kotlin {
    jvm("desktop")
    jvmToolchain(21)
    sourceSets.commonMain.dependencies {
        implementation("androidx.room3:room3-runtime:3.0.3")
        implementation("com.powersync:core:1.16.0")
        implementation("com.powersync:integration-room:1.16.0")
        implementation("androidx.sqlite:sqlite-bundled:2.7.1")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    }
}
dependencies { add("kspDesktop", "androidx.room3:room3-compiler:3.0.3") }
configure<androidx.room3.gradle.RoomExtension> { schemaDirectory("$projectDir/schemas") }
tasks.register<JavaExec>("verifyRoom") {
    dependsOn("desktopMainClasses")
    val target = kotlin.targets.getByName<org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget>("desktop")
    classpath = target.compilations.getByName("main").output.allOutputs + target.compilations.getByName("main").runtimeDependencyFiles
    mainClass.set("SpikeKt")
}

tasks.register<JavaExec>("verifySdk") {
    dependsOn("desktopMainClasses")
    val target = kotlin.targets.getByName<org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget>("desktop")
    classpath = target.compilations.getByName("main").output.allOutputs + target.compilations.getByName("main").runtimeDependencyFiles
    mainClass.set("SdkSpikeKt")
    standardInput = System.`in`
}
tasks.register<JavaExec>("verifyIsolation") {
    dependsOn("desktopMainClasses")
    val target = kotlin.targets.getByName<org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget>("desktop")
    classpath = target.compilations.getByName("main").output.allOutputs + target.compilations.getByName("main").runtimeDependencyFiles
    mainClass.set("SdkIsolationKt")
}

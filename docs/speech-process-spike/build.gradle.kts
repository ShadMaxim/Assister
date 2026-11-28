plugins { kotlin("multiplatform") version "2.4.21" }
kotlin { jvm("desktop"); jvmToolchain(21) }
tasks.register<JavaExec>("verifyBridge") {
    dependsOn("desktopMainClasses")
    val target = kotlin.targets.getByName<org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget>("desktop")
    classpath = target.compilations.getByName("main").output.allOutputs + target.compilations.getByName("main").runtimeDependencyFiles
    mainClass.set("SpikeKt")
    args(layout.projectDirectory.file("build/speech-helper").asFile.absolutePath)
}

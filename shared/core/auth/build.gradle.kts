plugins {
    alias(libs.plugins.assister.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.coroutines.core)
            implementation(projects.shared.core.platform.api)
        }
        commonTest.dependencies { implementation(libs.coroutines.test) }
        val jvmAndAndroidMain by creating { dependsOn(commonMain.get()) }
        desktopMain {
            dependsOn(jvmAndAndroidMain)
            dependencies { implementation(libs.jna) }
        }
        androidMain { dependsOn(jvmAndAndroidMain) }
    }
}

// Настоящий macOS Keychain в отдельной временной связке и нескольких тестовых JVM.
tasks.register<JavaExec>("runKeychainProcessCheck") {
    group = "verification"
    dependsOn("desktopTestClasses")
    classpath = files(
        kotlin.targets.getByName("desktop").compilations.getByName("test").output.allOutputs,
        kotlin.targets.getByName("desktop").compilations.getByName("test").runtimeDependencyFiles,
    )
    mainClass.set("app.assister.core.auth.KeychainProcessCheckKt")
}

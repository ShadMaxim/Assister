import org.gradle.api.Plugin
import org.gradle.api.Project

/** KMP-модуль с Compose Multiplatform. Тесты получают Skiko текущей ОС для рендера без окна. */
class KmpComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("assister.kmp.library")
            applyComposeMultiplatform()
            // Превью Android Studio рендерит через ComposeViewAdapter из ui-tooling: у плагина
            // KMP-библиотеки AGP нет debugImplementation, поэтому артефакт идёт в runtime Android.
            dependencies.add("androidRuntimeClasspath", library("compose-ui-tooling"))
        }
    }
}

/** Плагины и библиотеки Compose Multiplatform для уже подключённого KMP. */
internal fun Project.applyComposeMultiplatform() {
    pluginManager.apply("org.jetbrains.compose")
    pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
    commonMainDependencies {
        implementation(library("compose-runtime"))
        implementation(library("compose-foundation"))
        implementation(library("compose-material3"))
        implementation(library("compose-ui"))
        implementation(library("compose-ui-tooling-preview"))
    }
    desktopTestDependencies {
        implementation(composeDesktopForCurrentOs())
    }
}

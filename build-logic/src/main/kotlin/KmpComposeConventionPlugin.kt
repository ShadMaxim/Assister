import org.gradle.api.Plugin
import org.gradle.api.Project

/** KMP-модуль с Compose Multiplatform. Тесты получают Skiko текущей ОС для рендера без окна. */
class KmpComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("assister.kmp.library")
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
}

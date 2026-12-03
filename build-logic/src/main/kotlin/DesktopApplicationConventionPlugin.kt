import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Desktop-приложение: только цель desktop JVM, Compose Multiplatform с нативной частью
 * текущей ОС и Metro. Android-цели, как у `assister.kmp.compose`, здесь нет.
 */
class DesktopApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        applyKmpConventionBase()
        applyComposeMultiplatform()
        pluginManager.apply("assister.metro")
        desktopMainDependencies {
            implementation(composeDesktopForCurrentOs())
        }
    }
}

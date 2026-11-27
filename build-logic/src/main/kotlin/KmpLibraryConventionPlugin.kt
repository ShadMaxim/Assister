import org.gradle.api.Plugin
import org.gradle.api.Project
import java.time.Duration
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.withType

/**
 * Базовый KMP-модуль: пока одна цель — desktop JVM. Android-цель добавляется здесь же,
 * когда начнётся этап Android, и сразу появится во всех модулях.
 *
 * Модули `api`, `impl` и `ui` разных фич называются одинаково, поэтому имя Kotlin-модуля
 * и jar строится из полного пути: иначе совпадут файлы `kotlin_module` в `META-INF`, а при
 * упаковке приложения — имена jar.
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        val uniqueName = path.removePrefix(":").replace(':', '-')
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        kotlinMultiplatform {
            jvm("desktop") {
                compilerOptions {
                    moduleName.set(uniqueName)
                }
            }
            jvmToolchain(21)
            sourceSets.all {
                languageSettings.optIn("kotlin.time.ExperimentalTime")
            }
        }
        commonTestDependencies {
            implementation(kotlin("test"))
        }
        tasks.withType<Jar>().matching { it.name == "desktopJar" }.configureEach {
            archiveBaseName.set(uniqueName)
        }
        // Зависший тест на корутинах не должен держать сборку бесконечно.
        tasks.withType<Test>().configureEach {
            timeout.set(Duration.ofMinutes(5))
        }
    }
}

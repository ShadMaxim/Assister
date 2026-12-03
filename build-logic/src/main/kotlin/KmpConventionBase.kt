import java.time.Duration
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.withType

/**
 * Модули `api`, `impl` и `ui` разных фич называются одинаково, поэтому имя Kotlin-модуля
 * и jar строится из полного пути: иначе совпадут файлы `kotlin_module` в `META-INF`, а при
 * упаковке приложения — имена jar.
 */
internal val Project.uniqueModuleName: String
    get() = path.removePrefix(":").replace(':', '-')

/**
 * Общая часть KMP-библиотек и desktop-приложения: цель desktop JVM на JDK 21 и тесты с таймаутом.
 */
internal fun Project.applyKmpConventionBase() {
    val uniqueName = uniqueModuleName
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


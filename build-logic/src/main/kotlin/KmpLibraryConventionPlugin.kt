import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import java.time.Duration
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType

/**
 * Базовый KMP-модуль с целями desktop JVM и Android. Android-цель подключается плагином
 * KMP-библиотеки AGP; namespace строится из пути модуля, как и имя Kotlin-модуля.
 *
 * Модули `api`, `impl` и `ui` разных фич называются одинаково, поэтому имя Kotlin-модуля
 * и jar строится из полного пути: иначе совпадут файлы `kotlin_module` в `META-INF`, а при
 * упаковке приложения — имена jar.
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        val uniqueName = path.removePrefix(":").replace(':', '-')
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.android.kotlin.multiplatform.library")
        kotlinMultiplatform {
            jvm("desktop") {
                compilerOptions {
                    moduleName.set(uniqueName)
                }
            }
            (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
                namespace = "app.assister." + path.removePrefix(":").replace(':', '.').replace('-', '_')
                compileSdk = version("android-compileSdk").toInt()
                minSdk = version("android-minSdk").toInt()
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

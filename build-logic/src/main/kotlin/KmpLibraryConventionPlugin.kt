import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.configure

/**
 * Базовый KMP-модуль с целями desktop JVM и Android. Android-цель подключается плагином
 * KMP-библиотеки AGP; namespace строится из пути модуля, как и имя Kotlin-модуля.
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        applyKmpConventionBase()
        pluginManager.apply("com.android.kotlin.multiplatform.library")
        kotlinMultiplatform {
            (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
                namespace = "app.assister." + path.removePrefix(":").replace(':', '.').replace('-', '_')
                compileSdk = version("android-compileSdk").toInt()
                minSdk = version("android-minSdk").toInt()
                compilerOptions {
                    moduleName.set(uniqueModuleName)
                }
            }
        }
    }
}

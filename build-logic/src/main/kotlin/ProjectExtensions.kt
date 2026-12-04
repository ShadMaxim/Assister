import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinDependencyHandler

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun Project.library(alias: String): Provider<MinimalExternalModuleDependency> =
    libs.findLibrary(alias).orElseThrow { IllegalStateException("В libs.versions.toml нет библиотеки $alias") }

/** Артефакт Compose Desktop с нативной частью Skiko для ОС и архитектуры сборочной машины. */
internal fun Project.composeDesktopForCurrentOs(): String {
    val os = System.getProperty("os.name").lowercase()
    val platform = when {
        os.contains("mac") -> "macos"
        os.contains("win") -> "windows"
        else -> "linux"
    }
    val arch = when (System.getProperty("os.arch")) {
        "aarch64", "arm64" -> "arm64"
        else -> "x64"
    }
    val version = libs.findVersion("compose").get().requiredVersion
    return "org.jetbrains.compose.desktop:desktop-jvm-$platform-$arch:$version"
}

internal fun Project.kotlinMultiplatform(block: KotlinMultiplatformExtension.() -> Unit) =
    extensions.configure<KotlinMultiplatformExtension>(block)

internal fun Project.commonMainDependencies(block: KotlinDependencyHandler.() -> Unit) =
    kotlinMultiplatform { sourceSets.getByName("commonMain").dependencies(block) }

internal fun Project.commonTestDependencies(block: KotlinDependencyHandler.() -> Unit) =
    kotlinMultiplatform { sourceSets.getByName("commonTest").dependencies(block) }

internal fun Project.desktopMainDependencies(block: KotlinDependencyHandler.() -> Unit) =
    kotlinMultiplatform { sourceSets.getByName("desktopMain").dependencies(block) }

internal fun Project.desktopTestDependencies(block: KotlinDependencyHandler.() -> Unit) =
    kotlinMultiplatform { sourceSets.getByName("desktopTest").dependencies(block) }

/** Жёсткое правило архитектуры: модули `api` и `ui` не зависят от `impl`. */
internal fun Project.forbidImplDependencies() {
    afterEvaluate {
        configurations.forEach { configuration ->
            configuration.dependencies.withType(ProjectDependency::class.java).forEach { dependency ->
                check(!dependency.path.endsWith(":impl")) {
                    "Модуль $path не может зависеть от ${dependency.path}: api и ui не зависят от impl."
                }
            }
        }
    }
}

internal fun Project.version(alias: String): String =
    libs.findVersion(alias).orElseThrow { IllegalStateException("В libs.versions.toml нет версии $alias") }.requiredVersion

/**
 * Правила UI-модулей фичи: `ui-desktop` и `ui-mobile` не зависят друг от друга, `ui-shared` — только
 * от своей фичи без форм-фактора, экраны другой фичи подключаются через её контракт `XxxUi` в api.
 * Тестам можно подключать UI других фич: например, рендер оболочки с настоящими экранами.
 */
internal fun Project.forbidForeignUiDependencies() {
    val layer = name
    val feature = parent?.path
    afterEvaluate {
        configurations.filterNot { it.name.contains("test", ignoreCase = true) }.forEach { configuration ->
            configuration.dependencies.withType(ProjectDependency::class.java).forEach { dependency ->
                val target = dependency.path
                val targetLayer = target.substringAfterLast(':')
                if (!target.startsWith(":shared:feature:") || !targetLayer.startsWith("ui")) return@forEach
                check(target.substringBeforeLast(':') == feature) {
                    "Модуль $path не может зависеть от $target: экраны другой фичи подключаются через её контракт XxxUi в api."
                }
                check(layer == targetLayer || targetLayer == "ui-shared") {
                    "Модуль $path не может зависеть от $target: $layer видит только ui-shared своей фичи."
                }
            }
        }
    }
}


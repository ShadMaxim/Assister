import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.withType

/** `feature/<name>/api`: интерфейс компонента, `UiState`, интенты и фабрика. Без реализаций. */
class FeatureApiConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("assister.kmp.library")
        commonMainDependencies {
            api(library("decompose"))
            api(library("coroutines-core"))
            api(library("compose-runtime"))
            api(library("kotlinx-collections-immutable"))
            // Контракт экрана XxxUi : Renderer<XxxComponent> лежит в api, реализации — в ui-desktop и ui-mobile.
            api(project(":shared:core:render"))
        }
        forbidImplDependencies()
    }
}

/** `feature/<name>/impl`: Decompose-компонент, MVIKotlin Store, мапперы и привязки Metro. */
class FeatureImplConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("assister.kmp.library")
        pluginManager.apply("assister.metro")
        commonMainDependencies {
            implementation(project(":shared:core:coroutines"))
            implementation(project(":shared:core:decompose"))
            implementation(project(":shared:domain:api"))
            implementation(library("decompose"))
            implementation(library("mvikotlin"))
            implementation(library("mvikotlin-coroutines"))
            implementation(library("coroutines-core"))
            implementation(library("kotlinx-collections-immutable"))
        }
        commonTestDependencies {
            implementation(library("coroutines-test"))
            implementation(library("mvikotlin-main"))
        }
    }
}

/** `feature/<name>/ui`: Compose-экран, который получает компонент из `api`. */
class FeatureUiConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("assister.kmp.compose")
        // Реализации XxxUi привязываются к контрактам через @ContributesBinding.
        pluginManager.apply("assister.metro")
        commonMainDependencies {
            implementation(project(":shared:core:ui"))
            implementation(project(":shared:core:render"))
            implementation(library("decompose"))
            implementation(library("decompose-compose"))
            implementation(library("kotlinx-collections-immutable"))
        }
        forbidImplDependencies()
        forbidForeignUiDependencies()
        // Рендер-тесты сохраняют PNG экранов сюда; по ним проверяется внешний вид без окна.
        tasks.withType<Test>().configureEach {
            systemProperty("assister.renderDir", layout.buildDirectory.dir("screen-preview").get().asFile.absolutePath)
        }
    }
}

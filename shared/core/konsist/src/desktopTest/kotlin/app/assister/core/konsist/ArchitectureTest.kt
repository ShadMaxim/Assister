package app.assister.core.konsist

import app.assister.core.konsist.parser.parenthesizedContentAt
import app.assister.core.konsist.parser.splitTopLevelCommaSeparated
import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import kotlin.test.Test
import kotlin.test.assertTrue as assertNotEmpty

/** Правила из AGENTS.md, которые не проверяют convention plugins. */
class ArchitectureTest {

    private val files: List<KoFileDeclaration> =
        Konsist.scopeFromProject().files.filterNot { "/build/" in it.path || "/build-logic/" in it.path || "/docs/" in it.path }

    private val mainFiles = files.filter { "/src/commonMain/" in it.path || "/src/desktopMain/" in it.path || "/src/androidMain/" in it.path }

    @Test
    fun `use case contract lives in its own file with the same name`() {
        files.filter { "/shared/domain/api/src/commonMain/" in it.path && it.packagee?.name?.endsWith(".usecase") == true }
            .requireNotEmpty()
            .assertTrue { file ->
                val declarations = file.interfaces(includeNested = false)
                declarations.size == 1 && file.classes(includeNested = false).isEmpty() &&
                    declarations.single().name == file.name && file.name.endsWith("UseCase")
            }
    }

    @Test
    fun `features receive use cases, not repositories`() {
        mainFiles.filter { "/shared/feature/" in it.path }
            .flatMap { it.classes(includeNested = true) }
            .requireNotEmpty()
            .assertFalse { declaration ->
                declaration.primaryConstructor?.parameters.orEmpty().any { it.type.name.endsWith("Repository") }
            }
    }

    @Test
    fun `operating system is read only by HostOs binding`() {
        mainFiles.filterNot { "/shared/core/platform/impl/" in it.path }
            .requireNotEmpty()
            .assertFalse { "\"os.name\"" in it.text }
    }

    @Test
    fun `common code does not use JVM API`() {
        files.filter { "/src/commonMain/" in it.path }
            .requireNotEmpty()
            .assertFalse { file -> file.imports.any { it.name.startsWith("java.") || it.name.startsWith("javax.") } }
    }

    @Test
    fun `startup steps are contributed into the app graph`() {
        mainFiles.flatMap { it.classes(includeNested = false) }
            .filter { declaration -> declaration.parents().any { it.name == "StartupStep" } }
            .requireNotEmpty()
            .assertTrue { it.hasAnnotationWithName("ContributesIntoSet") }
    }

    @Test
    fun `feature components are assisted and bound through factories`() {
        mainFiles.filter { "/shared/feature/" in it.path && "/impl/" in it.path }
            .flatMap { it.classes(includeNested = false) }
            .filter { it.name.startsWith("Default") && it.name.endsWith("Component") }
            .requireNotEmpty()
            .assertTrue { it.hasAnnotationWithName("AssistedInject") }
    }

    @Test
    fun `screen implementations are bound into the app graph`() {
        mainFiles.filter { "/shared/feature/" in it.path && ("/ui-desktop/" in it.path || "/ui-mobile/" in it.path || "/ui-ios/" in it.path) }
            .flatMap { it.classes(includeNested = false) }
            .filter { declaration -> declaration.parents().any { it.name.endsWith("Ui") } }
            .requireNotEmpty()
            .assertTrue { it.hasAnnotationWithName("ContributesBinding") }
    }

    @Test
    fun `production code does not block coroutine threads`() {
        mainFiles.filterNot { it.path.endsWith("/apps/desktop/src/desktopMain/kotlin/app/assister/desktop/Main.kt") }.requireNotEmpty().assertFalse { file ->
            Regex("\\brunBlocking\\s*\\{").containsMatchIn(file.text)
        }
    }

    @Test
    fun `production code does not print directly to stdout`() {
        mainFiles.filterNot { it.path.endsWith("/apps/desktop/src/desktopMain/kotlin/app/assister/desktop/Main.kt") }.requireNotEmpty().assertFalse { file ->
            Regex("\\bprintln\\s*\\(").containsMatchIn(file.text)
        }
    }

    @Test
    fun `use cases do not depend on Android APIs`() {
        files.filter { "/shared/domain/api/src/commonMain/" in it.path && it.name.endsWith("UseCase") }
            .requireNotEmpty()
            .assertFalse { file -> file.imports.any { it.name.startsWith("android.") } }
    }

    @Test
    fun `Compose lazy collection items provide stable keys`() {
        files.filter { "/src/" in it.path && "/shared/feature/" in it.path && it.text.contains("@Composable") }
            .requireNotEmpty()
            .assertFalse { file ->
                Regex("\\bitems\\s*\\(").findAll(file.text).any { match ->
                    file.text.parenthesizedContentAt(match.range.last).splitTopLevelCommaSeparated()
                        .none { Regex("^\\s*key\\s*=").containsMatchIn(it) }
                }
            }
    }

    /** Пустой список прошёл бы любое правило: так ломается фильтр после переноса файлов. */
    private fun <T> List<T>.requireNotEmpty(): List<T> = also { assertNotEmpty(it.isNotEmpty(), "Правилу нечего проверять") }
}

package app.assister.core.konsist.parser

import com.lemonappdev.konsist.api.Konsist
import kotlin.test.Test
import kotlin.test.assertTrue

class ProjectCallStyleTest {
    @Test
    fun `production calls use named arguments on separate lines`() {
        val files = Konsist.scopeFromProject().files.filter { file ->
            ("/shared/" in file.path || "/apps/" in file.path) &&
                listOf("/src/commonMain/", "/src/desktopMain/", "/src/androidMain/").any { it in file.path } &&
                "/build/" !in file.path
        }
        assertTrue(files.isNotEmpty(), "No production Kotlin sources found")
        val violations = files.flatMap { file ->
            KotlinCallStyleAnalyzer.inspect(file.text).map { violation ->
                "${file.path}:${violation.line}: ${violation.message}"
            }
        }
        assertTrue(violations.isEmpty(), violations.joinToString("\n", prefix = "Call style violations:\n"))
    }
}

package app.assister.core.konsist.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class KotlinCallStyleAnalyzerTest {

    @Test
    fun `reports positional arguments in multiline calls`() {
        val violations = KotlinCallStyleAnalyzer.inspect("""
            fun sample() {
            render(
                "title",
                style = style,
            )
            }
        """.trimIndent())

        assertEquals(1, violations.size)
        assertEquals("all arguments must be named", violations.single().message)
    }

    @Test
    fun `accepts arguments on same line`() {
        val violations = KotlinCallStyleAnalyzer.inspect("fun sample() { render(text = \"a,b\", style = style) }")

        assertEquals(emptyList(), violations)
    }

    @Test
    fun `accepts named arguments on separate lines despite nested commas`() {
        val violations = KotlinCallStyleAnalyzer.inspect("""
            fun sample() {
            render(
                text = format(
                    pattern = "a,b",
                    value = value,
                ),
                style = style,
            )
            }
        """.trimIndent())

        assertEquals(emptyList(), violations)
    }
}

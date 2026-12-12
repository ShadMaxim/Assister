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

    @Test
    fun `accepts unnamed vararg arguments on separate lines`() {
        val violations = KotlinCallStyleAnalyzer.inspect("""
            fun sample() {
            listOf(
                first,
                second,
            )
            }
        """.trimIndent())

        assertEquals(emptyList(), violations)
    }

    @Test
    fun `reports vararg arguments sharing a line`() {
        val violations = KotlinCallStyleAnalyzer.inspect("""
            fun sample() {
            listOf(first, second,
                third)
            }
        """.trimIndent())

        assertEquals(listOf("each argument must start on a new line"), violations.map { it.message })
    }

    @Test
    fun `reports unnamed trailing lambda of vararg call`() {
        val violations = KotlinCallStyleAnalyzer.inspect("""
            fun sample() {
            CompositionLocalProvider(
                LocalA provides a,
                LocalB provides b,
            ) {
                Content()
            }
            }
        """.trimIndent())

        assertEquals(listOf("all arguments must be named"), violations.map { it.message })
    }

    @Test
    fun `accepts named content after vararg arguments`() {
        val violations = KotlinCallStyleAnalyzer.inspect("""
            fun sample() {
            CompositionLocalProvider(
                LocalA provides a,
                LocalB provides b,
                content = { Content() },
            )
            }
        """.trimIndent())

        assertEquals(emptyList(), violations)
    }

    @Test
    fun `reports unnamed arguments of functions without vararg`() {
        val violations = KotlinCallStyleAnalyzer.inspect("""
            fun sample() {
            render(
                first,
                second,
            )
            }
        """.trimIndent())

        assertEquals(listOf("all arguments must be named"), violations.map { it.message })
    }
}

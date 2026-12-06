package app.assister.core.konsist.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class KotlinStructureParsingTest {

    @Test
    fun `splits only top level commas`() {
        val arguments = "first, nested(value, other), listOf(1, 2), block { call(a, b) }"
            .splitTopLevelCommaSeparated()
            .map(String::trim)

        assertEquals(
            listOf("first", "nested(value, other)", "listOf(1, 2)", "block { call(a, b) }"),
            arguments,
        )
    }

    @Test
    fun `ignores commas in strings and comments`() {
        val arguments = "text = \"one, two\", /* , */ value = call(x, y), // ,\nlast = 3"
            .splitTopLevelCommaSeparated()
            .map(String::trim)

        assertEquals(listOf("text = \"one, two\"", "/* , */ value = call(x, y)", "// ,\nlast = 3"), arguments)
    }

    @Test
    fun `finds matching parenthesis around nested calls and literals`() {
        val source = "call(inner(1, 2), text = \" ) \" ) trailing"

        assertEquals(source.indexOf(" trailing") - 1, source.findMatchingParenEnd(source.indexOf('(')))
    }

    @Test
    fun `empty argument list has no arguments`() {
        assertEquals(emptyList(), " \n ".splitTopLevelCommaSeparated())
    }
}

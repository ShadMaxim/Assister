package app.assister.core.konsist.parser

internal class TopLevelStructureDepth {
    private var parenDepth = 0
    private var angleDepth = 0
    private var bracketDepth = 0
    private var braceDepth = 0

    fun isTopLevel(): Boolean =
        parenDepth == 0 &&
            angleDepth == 0 &&
            bracketDepth == 0 &&
            braceDepth == 0

    fun visit(text: CharSequence, index: Int) {
        when (text[index]) {
            '(' -> parenDepth++
            ')' -> parenDepth = (parenDepth - 1).coerceAtLeast(0)
            '[' -> bracketDepth++
            ']' -> bracketDepth = (bracketDepth - 1).coerceAtLeast(0)
            '{' -> braceDepth++
            '}' -> braceDepth = (braceDepth - 1).coerceAtLeast(0)
            '<' -> if (text.isTypeArgumentStart(index)) angleDepth++
            '>' -> if (text.isTypeArgumentEnd(index)) angleDepth = (angleDepth - 1).coerceAtLeast(0)
        }
    }
}

private fun CharSequence.isTypeArgumentStart(index: Int): Boolean {
    val previousCharacter = getOrNull(index - 1) ?: return false
    val nextCharacter = getOrNull(index + 1) ?: return false

    return previousCharacter.isTypeArgumentNeighbour() &&
        !nextCharacter.isWhitespace() &&
        nextCharacter != '='
}

private fun CharSequence.isTypeArgumentEnd(index: Int): Boolean {
    val previousCharacter = getOrNull(index - 1) ?: return false

    return previousCharacter.isTypeArgumentNeighbour()
}

private fun Char.isTypeArgumentNeighbour(): Boolean =
    isLetterOrDigit() || this in TYPE_ARGUMENT_NEIGHBOUR_SYMBOLS

private val TYPE_ARGUMENT_NEIGHBOUR_SYMBOLS = setOf('_', '.', '?', '*', '<', '>', ')', ']')

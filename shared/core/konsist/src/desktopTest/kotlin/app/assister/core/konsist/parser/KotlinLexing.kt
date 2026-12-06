package app.assister.core.konsist.parser

internal fun String.skipLiteralOrComment(startIndex: Int): Int? =
    skipQuotedLiteral(startIndex)
        ?: skipLineComment(startIndex)
        ?: skipBlockComment(startIndex)

internal fun String.skipWhitespaceOrComment(startIndex: Int): Int? {
    if (startIndex >= length) {
        return null
    }

    if (this[startIndex].isWhitespace()) {
        var currentIndex = startIndex
        while (currentIndex < length && this[currentIndex].isWhitespace()) {
            currentIndex++
        }
        return currentIndex
    }

    return skipLineComment(startIndex) ?: skipBlockComment(startIndex)
}

internal fun String.skipWhitespaceAndComments(startIndex: Int): Int {
    var currentIndex = startIndex
    while (true) {
        val next = skipWhitespaceOrComment(currentIndex) ?: return currentIndex
        currentIndex = next
    }
}

internal fun String.skipQuotedLiteral(startIndex: Int): Int? {
    if (startIndex >= length) {
        return null
    }

    if (startsWith("\"\"\"", startIndex)) {
        var currentIndex = startIndex + 3

        while (currentIndex + 2 < length && !startsWith("\"\"\"", currentIndex)) {
            currentIndex++
        }

        return (currentIndex + 3).coerceAtMost(length)
    }

    val quote = this[startIndex]
    if (quote != '"' && quote != '\'') {
        return null
    }

    var currentIndex = startIndex + 1
    while (currentIndex < length) {
        if (this[currentIndex] == '\\') {
            currentIndex += 2
            continue
        }

        if (this[currentIndex] == quote) {
            return currentIndex + 1
        }

        currentIndex++
    }

    return length
}

internal fun String.skipLineComment(startIndex: Int): Int? {
    if (!startsWith("//", startIndex)) {
        return null
    }

    var currentIndex = startIndex + 2

    while (currentIndex < length && this[currentIndex] != '\n') {
        currentIndex++
    }

    return if (currentIndex < length) currentIndex + 1 else currentIndex
}

internal fun String.skipBlockComment(startIndex: Int): Int? {
    if (!startsWith("/*", startIndex)) {
        return null
    }

    var currentIndex = startIndex + 2

    while (currentIndex + 1 < length && !startsWith("*/", currentIndex)) {
        currentIndex++
    }

    return (currentIndex + 2).coerceAtMost(length)
}

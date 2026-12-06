package app.assister.core.konsist.parser

internal fun String.findMatchingParenEnd(startIndex: Int): Int {
    var currentIndex = startIndex
    var parenDepth = 0

    while (currentIndex < length) {
        val skippedIndex = skipLiteralOrComment(currentIndex)
        if (skippedIndex != null) {
            currentIndex = skippedIndex
            continue
        }

        when (this[currentIndex]) {
            '(' -> parenDepth++

            ')' -> {
                parenDepth--
                if (parenDepth == 0) {
                    return currentIndex
                }
            }
        }

        currentIndex++
    }

    return length
}

internal fun String.findMatchingBraceEnd(startIndex: Int): Int {
    var currentIndex = startIndex
    var braceDepth = 0

    while (currentIndex < length) {
        val skippedIndex = skipLiteralOrComment(currentIndex)
        if (skippedIndex != null) {
            currentIndex = skippedIndex
            continue
        }

        when (this[currentIndex]) {
            '{' -> braceDepth++

            '}' -> {
                braceDepth--
                if (braceDepth == 0) {
                    return currentIndex
                }
            }
        }

        currentIndex++
    }

    return length
}

internal fun String.parenthesizedContentAt(openParenIndex: Int): String =
    substring(startIndex = openParenIndex + 1, endIndex = findMatchingParenEnd(startIndex = openParenIndex))

internal fun String.splitTopLevelCommaSeparated(): List<String> {
    if (isBlank()) {
        return emptyList()
    }

    val parts = mutableListOf<String>()
    val nesting = TopLevelStructureDepth()
    var currentIndex = 0
    var segmentStart = 0

    while (currentIndex < length) {
        val skippedIndex = skipLiteralOrComment(currentIndex)
        if (skippedIndex != null) {
            currentIndex = skippedIndex
            continue
        }

        val currentCharacter = this[currentIndex]
        if (currentCharacter == ',' && nesting.isTopLevel()) {
            parts += substring(startIndex = segmentStart, endIndex = currentIndex)
            segmentStart = currentIndex + 1
        }
        nesting.visit(text = this, index = currentIndex)

        currentIndex++
    }

    parts += substring(startIndex = segmentStart)
    return parts
}

internal fun String.substringBeforeTopLevel(target: Char): String {
    val separatorIndex = indexOfTopLevel(target)
    return if (separatorIndex >= 0) substring(startIndex = 0, endIndex = separatorIndex) else this
}

internal fun String.lastIndexOfTopLevel(target: Char): Int {
    var lastIndex = -1
    var nextIndex = indexOfTopLevel(target)

    while (nextIndex >= 0) {
        lastIndex = nextIndex
        nextIndex = indexOfTopLevel(target = target, startIndex = nextIndex + 1)
    }

    return lastIndex
}

internal fun String.indexOfTopLevel(target: Char, startIndex: Int = 0): Int {
    val nesting = TopLevelStructureDepth()
    var currentIndex = startIndex

    while (currentIndex < length) {
        val skippedIndex = skipLiteralOrComment(currentIndex)
        if (skippedIndex != null) {
            currentIndex = skippedIndex
            continue
        }

        val currentCharacter = this[currentIndex]
        if (currentCharacter == target && nesting.isTopLevel()) {
            return currentIndex
        }
        nesting.visit(text = this, index = currentIndex)

        currentIndex++
    }

    return -1
}

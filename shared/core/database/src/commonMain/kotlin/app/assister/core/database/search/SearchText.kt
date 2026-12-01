package app.assister.core.database.search

/**
 * Нормализация для полнотекстового индекса (S01, S02): одинаково применяется к индексируемому тексту и запросу.
 * Слова в нижнем регистре, «ё» → «е»; кириллические слова длиннее двух букв сокращаются до основы, остальные остаются целыми.
 */
object SearchText {
    private val wordPattern = Regex("[\\p{L}\\p{N}]+")

    /** Версия нормализации. При смене правил индекс перестраивается при запуске. */
    const val VERSION = "1"

    fun words(text: String): List<String> =
        wordPattern.findAll(text.lowercase().replace('ё', 'е')).map { it.value }.toList()

    fun term(word: String): String =
        if (word.length > 2 && word.all { it in 'а'..'я' }) RussianStemmer.stem(word).ifEmpty { word } else word

    /** Строка основ для колонки индекса. */
    fun terms(text: String): String = words(text).joinToString(" ", transform = ::term)

    /** Ищет тот же префикс основы, но возвращает позиции в ненормализованном заголовке. */
    fun titleMatches(title: String, queryTerms: List<String>): List<IntRange> =
        wordPattern.findAll(title).mapNotNull { match ->
            val titleTerm = words(match.value).firstOrNull()?.let(::term) ?: return@mapNotNull null
            val prefix = queryTerms.filter { titleTerm.startsWith(it) }.maxByOrNull { it.length }
                ?: return@mapNotNull null
            val length = prefix.length.coerceAtMost(match.value.length)
            match.range.first until (match.range.first + length)
        }.toList()

    /**
     * Выражение MATCH FTS4: каждое слово — префикс основы, все слова обязательны; `null` — пустой запрос.
     * Термы состоят только из букв и цифр в нижнем регистре, поэтому не совпадают с операторами FTS (`OR`, `NEAR`).
     */
    fun matchQuery(query: String): String? =
        words(query).takeIf { it.isNotEmpty() }?.joinToString(" ") { "${term(it)}*" }
}

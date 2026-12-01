package app.assister.core.database.search

/**
 * Нормализация для полнотекстового индекса (S01, S02): одинаково применяется к индексируемому тексту и запросу.
 * Слова в нижнем регистре, «ё» → «е»; кириллические слова длиннее двух букв сокращаются до основы, остальные остаются целыми.
 */
object SearchText {
    /** Версия нормализации. При смене правил индекс перестраивается при запуске. */
    const val VERSION = "1"

    fun words(text: String): List<String> =
        text.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    fun term(word: String): String =
        if (word.length > 2 && word.all { it in 'а'..'я' }) RussianStemmer.stem(word).ifEmpty { word } else word

    /** Строка основ для колонки индекса. */
    fun terms(text: String): String = words(text).joinToString(" ", transform = ::term)

    /**
     * Выражение MATCH FTS4: каждое слово — префикс основы, все слова обязательны; `null` — пустой запрос.
     * Термы состоят только из букв и цифр в нижнем регистре, поэтому не совпадают с операторами FTS (`OR`, `NEAR`).
     */
    fun matchQuery(query: String): String? =
        words(query).takeIf { it.isNotEmpty() }?.joinToString(" ") { "${term(it)}*" }
}

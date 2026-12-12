package app.assister.core.database.search

/**
 * Перенос алгоритма Snowball Russian (BSD, snowballstem.org) на Kotlin без зависимостей.
 * Принимает слово в нижнем регистре с «е» вместо «ё», возвращает основу.
 */
internal object RussianStemmer {
    private const val VOWELS = "аеиоуыэюя"

    private val perfectiveGerund1 = listOf("вшись", "вши", "в")
    private val perfectiveGerund2 = listOf("ившись", "ывшись", "ивши", "ывши", "ив", "ыв")
    private val adjective = listOf(
        "ими",
        "ыми",
        "его",
        "ого",
        "ему",
        "ому",
        "ее",
        "ие",
        "ые",
        "ое",
        "ей",
        "ий",
        "ый",
        "ой",
        "ем",
        "им",
        "ым",
        "ом",
        "их",
        "ых",
        "ую",
        "юю",
        "ая",
        "яя",
        "ою",
        "ею",
    )
    private val participle1 = listOf("ем", "нн", "вш", "ющ", "щ")
    private val participle2 = listOf("ивш", "ывш", "ующ")
    private val reflexive = listOf("ся", "сь")
    private val verb1 = listOf("ете", "йте", "ешь", "нно", "ла", "на", "ли", "ем", "ло", "но", "ет", "ют", "ны", "ть", "й", "л", "н")
    private val verb2 = listOf(
        "ейте",
        "уйте",
        "ила",
        "ыла",
        "ена",
        "ите",
        "или",
        "ыли",
        "ило",
        "ыло",
        "ено",
        "ует",
        "уют",
        "ены",
        "ить",
        "ыть",
        "ишь",
        "ей",
        "уй",
        "ил",
        "ыл",
        "им",
        "ым",
        "ен",
        "ят",
        "ит",
        "ыт",
        "ую",
        "ю",
    )
    private val noun = listOf(
        "иями",
        "ями",
        "ами",
        "ией",
        "иям",
        "ием",
        "иях",
        "ев",
        "ов",
        "ие",
        "ье",
        "еи",
        "ии",
        "ей",
        "ой",
        "ий",
        "ям",
        "ем",
        "ам",
        "ом",
        "ах",
        "ях",
        "ию",
        "ью",
        "ия",
        "ья",
        "а",
        "е",
        "и",
        "й",
        "о",
        "у",
        "ы",
        "ь",
        "ю",
        "я",
    )
    private val superlative = listOf("ейше", "ейш")
    private val derivational = listOf("ость", "ост")

    fun stem(word: String): String {
        val rv = word.indexOfFirst { it in VOWELS }.let { if (it < 0) return word else it + 1 }
        val r2 = region(word, region(word, 0))
        var w = word

        // Шаг 1.
        val gerund = removeGroup(w, rv, perfectiveGerund1, perfectiveGerund2)
        if (gerund != null) {
            w = gerund
        } else {
            w = remove(w, rv, reflexive) ?: w
            val adjectival = remove(w, rv, adjective)?.let { base -> removeGroup(base, rv, participle1, participle2) ?: base }
            w = adjectival ?: removeGroup(w, rv, verb1, verb2) ?: remove(w, rv, noun) ?: w
        }
        // Шаг 2.
        if (w.endsWith("и") && w.length - 1 >= rv) w = w.dropLast(1)
        // Шаг 3.
        remove(w, r2, derivational)?.let { w = it }
        // Шаг 4.
        when {
            w.endsWith("нн") && w.length - 2 >= rv -> w = w.dropLast(1)
            else -> {
                val stripped = remove(w, rv, superlative)
                if (stripped != null) {
                    w = stripped
                    if (w.endsWith("нн") && w.length - 2 >= rv) w = w.dropLast(1)
                } else if (w.endsWith("ь") && w.length - 1 >= rv) {
                    w = w.dropLast(1)
                }
            }
        }
        return w
    }

    /** Начало области после первой согласной, следующей за гласной (R1 относительно [from]). */
    private fun region(word: String, from: Int): Int {
        for (i in from + 1 until word.length) {
            if (word[i] !in VOWELS && word[i - 1] in VOWELS) return i + 1
        }
        return word.length
    }

    /** Самое длинное окончание из [endings], целиком лежащее в области с [start]. */
    private fun remove(word: String, start: Int, endings: List<String>): String? =
        endings.filter { word.endsWith(it) && word.length - it.length >= start }.maxByOrNull { it.length }?.let { word.dropLast(it.length) }

    /** Окончания первой группы удаляются только после «а» или «я» внутри области. */
    private fun removeGroup(word: String, start: Int, afterAYa: List<String>, plain: List<String>): String? {
        val first = afterAYa.filter { e ->
            word.endsWith(e) && word.length - e.length - 1 >= start && word[word.length - e.length - 1].let { it == 'а' || it == 'я' }
        }.maxByOrNull { it.length }
        val second = plain.filter { word.endsWith(it) && word.length - it.length >= start }.maxByOrNull { it.length }
        val best = listOfNotNull(first, second).maxByOrNull { it.length } ?: return null
        return word.dropLast(best.length)
    }
}

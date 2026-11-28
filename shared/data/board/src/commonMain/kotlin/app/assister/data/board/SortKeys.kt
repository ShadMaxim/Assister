package app.assister.data.board

/**
 * Ключи сортировки (fractional indexing): строка, между любыми двумя ключами всегда найдётся
 * третий. Перестановка карточки меняет одну запись, а правки с разных устройств не требуют
 * перенумерации. Ключ — дробная часть числа в системе счисления по [DIGITS], без конечных нулей.
 */
object SortKeys {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

    /** Ключ строго между [before] и [after]; `null` означает начало или конец списка. */
    fun between(before: String?, after: String?): String {
        val start = before.orEmpty()
        require(after == null || start < after) { "Ключ $before должен быть меньше $after" }
        return midpoint(start, after)
    }

    /** Ключ после [last] — для добавления в конец списка. */
    fun after(last: String?): String = between(last, null)

    /** [count] возрастающих ключей подряд — для начального порядка, например при переносе данных. */
    fun sequence(count: Int): List<String> {
        var previous: String? = null
        return List(count) { after(previous).also { previous = it } }
    }

    private fun midpoint(a: String, b: String?): String {
        if (b != null) {
            var common = 0
            while (common < b.length && (a.getOrNull(common) ?: DIGITS[0]) == b[common]) common++
            if (common > 0) return b.substring(0, common) + midpoint(a.drop(common), b.drop(common))
        }
        val digitA = if (a.isEmpty()) 0 else DIGITS.indexOf(a[0])
        val digitB = if (b == null) DIGITS.length else DIGITS.indexOf(b[0])
        return if (digitB - digitA > 1) {
            DIGITS[(digitA + digitB + 1) / 2].toString()
        } else if (b != null && b.length > 1) {
            b.substring(0, 1)
        } else {
            DIGITS[digitA] + midpoint(a.drop(1), null)
        }
    }
}

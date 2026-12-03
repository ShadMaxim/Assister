package app.assister.domain.api.link

/**
 * Принимает только абсолютные HTTP(S)-адреса с именем узла: без данных пользователя, с портом 1–65535
 * или без порта. Разбор повторяет `java.net.URI` (RFC 2396 с поправками RFC 2732), чтобы результат
 * не зависел от платформы: имя узла — ASCII-метки или IPv4, IPv6 — в квадратных скобках.
 */
fun isValidWebAddress(value: String): Boolean = WebAddressParser(value).isValid()

private class WebAddressParser(private val input: String) {
    private val n = input.length

    fun isValid(): Boolean {
        val schemeEnd = input.indexOfFirst { it == ':' || it == '/' || it == '?' || it == '#' }
        if (schemeEnd <= 0 || input[schemeEnd] != ':') return false
        val scheme = input.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return false
        var p = schemeEnd + 1
        if (!input.startsWith("//", p)) return false
        p += 2
        val authorityEnd = indexOfAny(p, "/?#")
        if (authorityEnd == p || !isServerAuthority(p, authorityEnd)) return false
        p = authorityEnd
        val pathEnd = indexOfAny(p, "?#")
        if (!checkChars(p, pathEnd, ::isPathChar)) return false
        p = pathEnd
        if (at(p, '?')) {
            val queryEnd = indexOfAny(p + 1, "#")
            if (!checkChars(p + 1, queryEnd, ::isUricChar)) return false
            p = queryEnd
        }
        if (at(p, '#') && !checkChars(p + 1, n, ::isUricChar)) return false
        return true
    }

    /** `host [ ":" port ]`, где хост — IPv6 в скобках, IPv4 или имя узла; данные пользователя не допускаются. */
    private fun isServerAuthority(start: Int, end: Int): Boolean {
        if (indexOf('@', start, end) >= 0) return false
        val hostEnd = when {
            at(start, '[') -> ipv6ReferenceEnd(start, end)
            else -> ipv4AddressEnd(start, end).takeIf { it > start } ?: hostnameEnd(start, end)
        }
        if (hostEnd <= start) return false
        if (hostEnd == end) return true
        if (input[hostEnd] != ':') return false
        val portStart = hostEnd + 1
        if (portStart == end) return true
        if (!(portStart until end).all { input[it].isAsciiDigit() }) return false
        val port = input.substring(portStart, end).toIntOrNull() ?: return false
        return port in 1..65535
    }

    /** IPv4, за которым идёт конец авторитета или `:`; иначе -1. */
    private fun ipv4AddressEnd(start: Int, end: Int): Int {
        val q = scanIpv4(start, end, strict = false)
        return if (q > start && (q == end || input[q] == ':')) q else -1
    }

    /** Четыре байта через точки в начале серии цифр и точек; [strict] — серия должна дойти до [end]. */
    private fun scanIpv4(start: Int, end: Int, strict: Boolean): Int {
        var m = start
        while (m < end && (input[m].isAsciiDigit() || input[m] == '.')) m++
        if (m <= start || (strict && m != end)) return -1
        var p = start
        for (index in 0 until 4) {
            if (index > 0) {
                if (!at(p, '.', m)) return -1
                p++
            }
            val q = byteEnd(p, m)
            if (q <= p) return -1
            p = q
        }
        return if (p < m) -1 else p
    }

    /** Цифры байта: значение не больше 255, число любой длины. */
    private fun byteEnd(start: Int, end: Int): Int {
        var p = start
        while (p < end && input[p].isAsciiDigit()) p++
        if (p == start) return -1
        val value = input.substring(start, p).toIntOrNull() ?: return -1
        return if (value <= 255) p else -1
    }

    /** Метки из букв, цифр и дефисов через точки; последняя метка составного имени начинается с буквы. */
    private fun hostnameEnd(start: Int, end: Int): Int {
        var p = start
        var lastLabel = -1
        while (p < end) {
            if (!input[p].isAsciiLetterOrDigit()) break
            lastLabel = p
            while (p < end && (input[p].isAsciiLetterOrDigit() || input[p] == '-')) p++
            if (input[p - 1] == '-') return -1
            if (!at(p, '.', end)) break
            p++
        }
        if (lastLabel < 0) return -1
        if (p < end && input[p] != ':') return -1
        if (lastLabel > start && !input[lastLabel].isAsciiLetter()) return -1
        return p
    }

    /** `[` IPv6 [ `%` идентификатор зоны ] `]`. */
    private fun ipv6ReferenceEnd(start: Int, end: Int): Int {
        val close = indexOf(']', start + 1, end)
        if (close <= start + 1) return -1
        val percent = indexOf('%', start + 1, close)
        val addressEnd = if (percent >= 0) percent else close
        if (!Ipv6(start + 1, addressEnd).isValid()) return -1
        if (percent >= 0) {
            if (percent + 1 == close) return -1
            if (!(percent + 1 until close).all { input[it].isAsciiLetterOrDigit() || input[it] == '_' || input[it] == '.' }) return -1
        }
        return close + 1
    }

    /** Грамматика RFC 2373: группы по 1–4 hex-цифры, одно `::`, IPv4 в конце; всего 16 байт. */
    private inner class Ipv6(private val start: Int, private val end: Int) {
        private var bytes = 0
        private var failed = false

        fun isValid(): Boolean {
            var p = start
            var compressed = false
            val q = hexSequenceEnd(p)
            if (q > p) {
                p = q
                if (atPair(p)) {
                    compressed = true
                    p = hexPostEnd(p + 2)
                } else if (at(p, ':', end)) {
                    p = ipv4End(p + 1)
                }
            } else if (atPair(p)) {
                compressed = true
                p = hexPostEnd(p + 2)
            }
            return !failed && p == end && bytes <= 16 && (compressed || bytes == 16) && !(compressed && bytes == 16)
        }

        private fun atPair(p: Int) = at(p, ':', end) && at(p + 1, ':', end)

        private fun hexSequenceEnd(start: Int): Int {
            if (failed) return -1
            var q = hexEnd(start, end)
            if (q <= start || at(q, '.', end)) return -1
            if (q > start + 4) return fail()
            bytes += 2
            var p = q
            while (p < end) {
                if (!at(p, ':', end) || at(p + 1, ':', end)) break
                p++
                q = hexEnd(p, end)
                if (q <= p) return fail()
                if (at(q, '.', end)) {
                    p--
                    break
                }
                if (q > p + 4) return fail()
                bytes += 2
                p = q
            }
            return p
        }

        private fun hexPostEnd(start: Int): Int {
            if (failed || start == end) return start
            val q = hexSequenceEnd(start)
            if (q > start) return if (at(q, ':', end)) ipv4End(q + 1) else q
            return ipv4End(start)
        }

        private fun ipv4End(start: Int): Int {
            if (failed) return -1
            val q = scanIpv4(start, end, strict = true)
            if (q <= start) return fail()
            bytes += 4
            return q
        }

        private fun fail(): Int {
            failed = true
            return -1
        }
    }

    private fun hexEnd(start: Int, end: Int): Int {
        var p = start
        while (p < end && input[p].isHexDigit()) p++
        return p
    }

    /** Разрешённые символы, `%XX` и видимые не-ASCII символы, как в `java.net.URI`. */
    private fun checkChars(start: Int, end: Int, allowed: (Char) -> Boolean): Boolean {
        var p = start
        while (p < end) {
            val c = input[p]
            when {
                c.code < 128 && allowed(c) -> p++
                c == '%' -> if (p + 3 <= end && input[p + 1].isHexDigit() && input[p + 2].isHexDigit()) p += 3 else return false
                c.isOtherVisible() -> p++
                else -> return false
            }
        }
        return true
    }

    private fun at(index: Int, c: Char, end: Int = n): Boolean = index < end && input[index] == c

    private fun indexOfAny(start: Int, chars: String): Int {
        var p = start
        while (p < n && input[p] !in chars) p++
        return p
    }

    private fun indexOf(c: Char, start: Int, end: Int): Int {
        for (p in start until end) if (input[p] == c) return p
        return -1
    }
}

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

private fun Char.isAsciiLetterOrDigit(): Boolean = isAsciiLetter() || isAsciiDigit()

private fun Char.isHexDigit(): Boolean = isAsciiDigit() || this in 'a'..'f' || this in 'A'..'F'

private fun Char.isUnreserved(): Boolean = isAsciiLetterOrDigit() || this in "-_.!~*'()"

private fun isPathChar(c: Char): Boolean = c.isUnreserved() || c in ":@&=+$,;/"

private fun isUricChar(c: Char): Boolean = c.isUnreserved() || c in ";/?:@&=+$,[]"

/** Не-ASCII символ, который не пробел и не управляющий: `java.net.URI` принимает его без экранирования. */
private fun Char.isOtherVisible(): Boolean =
    code > 128 && !isISOControl() &&
        category != CharCategory.SPACE_SEPARATOR &&
        category != CharCategory.LINE_SEPARATOR &&
        category != CharCategory.PARAGRAPH_SEPARATOR

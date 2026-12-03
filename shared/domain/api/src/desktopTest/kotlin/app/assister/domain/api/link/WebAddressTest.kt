package app.assister.domain.api.link

import java.net.URI
import java.net.URISyntaxException
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Общая реализация должна совпадать с прежней проверкой на `java.net.URI`. */
class WebAddressTest {
    private fun javaReference(value: String): Boolean = try {
        val uri = URI(value)
        uri.isAbsolute && uri.scheme.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null && (uri.port == -1 || uri.port in 1..65535)
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: URISyntaxException) {
        false
    }

    private val corpus = listOf(
        "https://example.com", "http://example.com/", "HTTPS://Example.COM/Path?q=1#frag", "https://пример.рф",
        "https://example.com/путь?запрос=да#якорь", "https://example.com:8080/a", "https://example.com:0",
        "https://example.com:65535", "https://example.com:65536", "https://example.com:", "https://example.com:080",
        "https://example.com:99999999999", "https://example.com:8a", "https://user@example.com", "https://@example.com",
        "https://user:pass@example.com/", "ftp://example.com", "mailto:user@example.com", "example.com", "//example.com",
        "http:example.com", "http:/example.com", "http://", "http:///path", "http://?q", "http://#f", "", " ",
        " https://example.com", "https://example.com ", "https://exa mple.com", "https://example.com/a b",
        "https://example.com/%20", "https://example.com/%2", "https://example.com/%zz", "https://example.com/a%",
        "https://example.com/\"quote\"", "https://example.com/<tag>", "https://example.com/a|b", "https://example.com/{x}",
        "https://example.com/a\\b", "https://example.com/^", "https://example.com/`", "https://example.com/[x]",
        "https://example.com/?[x]", "https://example.com/#[x]", "https://example.com/##", "https://example.com/?a?b",
        "https://example.com/a;b=c", "https://example.com/~user", "https://example.com/!$&'()*+,;=",
        "https://localhost", "http://localhost:3000", "http://123", "http://1.2.3", "http://1.2.3.4", "http://1.2.3.4:80",
        "http://256.1.1.1", "http://1.2.3.4.5", "http://01.002.0003.4", "http://1.2.3.4x", "http://a.1", "http://a.b1",
        "http://1a.com", "http://a-b.com", "http://-ab.com", "http://ab-.com", "http://a..com", "http://.com",
        "http://example.com.", "http://example.com..", "http://a_b.com", "http://xn--e1afmkfd.xn--p1ai",
        "http://[::1]", "http://[::1]:8080/", "http://[2001:db8::1]", "http://[2001:db8:0:0:0:0:0:1]",
        "http://[1:2:3:4:5:6:7:8]", "http://[1:2:3:4:5:6:7:8:9]", "http://[1:2:3:4:5:6:7]", "http://[::]",
        "http://[::ffff:1.2.3.4]", "http://[1:2:3:4:5:6:1.2.3.4]", "http://[1:2:3:4:5:6:7:1.2.3.4]",
        "http://[fe80::1%en0]", "http://[fe80::1%]", "http://[12345::1]", "http://[::1", "http://[]", "http://[1.2.3.4]",
        "http://[:1]", "http://[1::2::3]", "http://example.com/\u0000", "http://example.com/ ", "http://example.com/ ",
        "http://example.com/\u0085", "http://example.com/😀", "http://examéple.com",
        "https://t.me/assister", "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s", "https://ru.wikipedia.org/wiki/Канбан",
    )

    @Test fun matchesJavaUriOnCorpus() {
        corpus.forEach { value -> assertEquals(javaReference(value), isValidWebAddress(value), "«$value»") }
    }

    @Test fun matchesJavaUriOnRandomAddresses() {
        val random = Random(20261203)
        val parts = listOf(
            "http", "https", "HTTP", "ftp", ":", "//", "/", "?", "#", "@", "[", "]", ".", "-", "_", "%", "%2", "%41", "~",
            "a", "z", "Z", "0", "1", "9", "255", "256", "1.2.3.4", "::", ":8080", ":0", "example", "com", "пример", " ",
            "\t", "é", " ", "!", "$", "&", "'", "(", ")", "*", "+", ",", ";", "=", "\"", "<", ">", "\\", "^", "`", "{", "|", "}",
        )
        repeat(20_000) {
            val prefix = if (random.nextInt(4) == 0) "" else listOf("http://", "https://", "HTTP://", "http:").random(random)
            val value = prefix + List(random.nextInt(1, 8)) { parts.random(random) }.joinToString("")
            assertEquals(javaReference(value), isValidWebAddress(value), "«$value»")
        }
    }

    @Test fun acceptsTypicalLinksAndRejectsUnsafeOnes() {
        assertTrue(isValidWebAddress("https://example.com/path?q=1"))
        assertFalse(isValidWebAddress("https://user:password@example.com"))
        assertFalse(isValidWebAddress("javascript:alert(1)"))
        assertFalse(isValidWebAddress("file:///etc/passwd"))
    }
}

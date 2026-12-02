package app.assister.domain.api.link

import java.net.URI

actual fun isValidWebAddress(value: String): Boolean = try {
    val uri = URI(value)
    uri.isAbsolute && uri.scheme.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank() &&
        uri.rawUserInfo == null && (uri.port == -1 || uri.port in 1..65535)
} catch (_: IllegalArgumentException) { false }
  catch (_: java.net.URISyntaxException) { false }

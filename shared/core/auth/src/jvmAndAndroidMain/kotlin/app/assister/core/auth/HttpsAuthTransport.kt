package app.assister.core.auth

import java.io.ByteArrayOutputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Публичный API-ключ; пароли и токены передаются только по HTTPS и не логируются. */
class HttpsAuthTransport(projectUrl: String, private val publishableKey: String) : AuthTransport {
    private val base = if (projectUrl.isBlank()) null else URI(projectUrl.trimEnd('/')).also {
        require(it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null && it.query == null && it.fragment == null && it.path.isNullOrEmpty())
    }.toString()

    override suspend fun updatePassword(body: String, bearerToken: String) =
        request("PUT", "/auth/v1/user", body, bearerToken)

    override suspend fun post(path: String, body: String?, bearerToken: String?) =
        request("POST", path, body, bearerToken)

    private suspend fun request(method: String, path: String, body: String?, bearerToken: String?): AuthResponse = withContext(Dispatchers.IO) {
        require((path.startsWith("/auth/v1/") && !path.contains('#')) || path == WORKSPACE_RPC || path == DELETE_ACCOUNT)
        val connection = URI(checkNotNull(base) + path).toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = method
            connection.setRequestProperty("apikey", publishableKey)
            connection.setRequestProperty("Accept", "application/json")
            if (bearerToken != null) connection.setRequestProperty("Authorization", "Bearer $bearerToken")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = ByteArrayOutputStream()
            stream?.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    check(bytes.size() + count <= 131_072) { "Auth response exceeds limit" }
                    bytes.write(buffer, 0, count)
                }
            }
            AuthResponse(status, bytes.toString(Charsets.UTF_8.name()), connection.getHeaderField("Retry-After")?.trim()?.toIntOrNull())
        } finally {
            connection.disconnect()
        }
    }
}

package app.assister.desktop

import app.assister.core.auth.AuthResponse
import app.assister.core.auth.GoogleTestTransport
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.net.InetSocketAddress
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*

private val random = SecureRandom()
private fun encoded(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
private fun nonce() = encoded(ByteArray(32).also(random::nextBytes))
internal fun challenge(verifier: String) = encoded(MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray()))

internal class GoogleGrant(private val expected: String) {
    val code = nonce()
    private val used = AtomicBoolean()
    fun redeem(value: String, verifier: String): Boolean =
        value == code && challenge(verifier) == expected && used.compareAndSet(false, true)
}

/** The browser, provider and token exchange stay on this machine. No Google credentials. */
internal class DesktopGoogleTransport(
    private val timeoutMillis: Long = 120_000,
    private val browse: (URI) -> Unit = { Desktop.getDesktop().browse(it) },
) : GoogleTestTransport {
    private val owner = UUID.nameUUIDFromBytes("google@example.invalid".encodeToByteArray())
    private val workspace = UUID.nameUUIDFromBytes("workspace:$owner".encodeToByteArray())

    override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse = when {
        bearerToken != "google-test-access" -> AuthResponse(401, "")
        path == "/rest/v1/rpc/ensure_personal_workspace" ->
            AuthResponse(200, """[{"workspace_id":"$workspace","time_zone":"Europe/Minsk"}]""")
        path == "/auth/v1/logout?scope=local" -> AuthResponse(204, "")
        else -> AuthResponse(404, "")
    }

    override suspend fun authorize(): AuthResponse? = withContext(Dispatchers.IO) {
        val verifier = nonce()
        val grant = GoogleGrant(challenge(verifier))
        val state = nonce()
        val path = "/${nonce()}/"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val host = "127.0.0.1:${server.address.port}"
        val answer = CompletableDeferred<String>()
        val issued = AtomicReference<String?>(null)
        server.createContext("/") { exchange ->
            exchange.use { request ->
                val uri = request.requestURI
                val route = uri.rawPath
                val method = request.requestMethod
                val expected = issued.get()
                when {
                    request.requestHeaders.getFirst("Host") != host -> request.page(400, "Invalid host")
                    route == path && method == "GET" -> request.page(200, consent)
                    method == "POST" && route in listOf(path + "ok", path + "cancel", path + "error") -> {
                        val value = if (route == path + "ok") grant.code else route.substringAfterLast('/')
                        if (!issued.compareAndSet(null, value)) return@use request.page(400, "Already submitted")
                        request.responseHeaders.set("Location", "/callback?state=$state&code=$value")
                        request.sendResponseHeaders(303, -1)
                    }
                    route == "/callback" && method == "GET" && expected != null && !answer.isCompleted &&
                        uri.rawQuery == "state=$state&code=$expected" -> {
                        request.page(200, "Тест завершён. Вернитесь в Assister.")
                        answer.complete(expected)
                    }
                    else -> request.page(400, "Invalid request")
                }
            }
        }
        server.start()
        try {
            withTimeout(timeoutMillis) {
                browse(URI("http://$host$path"))
                when (val code = answer.await()) {
                    "cancel" -> null
                    "error" -> AuthResponse(403, "")
                    else -> {
                        check(grant.redeem(code, verifier))
                        val body = """{"access_token":"google-test-access","refresh_token":"google-test-refresh","expires_in":3600,"user":{"id":"$owner","email":"google@example.invalid"}}"""
                        AuthResponse(200, body)
                    }
                }
            }
        } finally {
            server.stop(0)
        }
    }

    private fun HttpExchange.page(status: Int, html: String) {
        responseHeaders.set("Content-Type", "text/html; charset=utf-8")
        responseHeaders.set("Cache-Control", "no-store")
        responseHeaders.set("Referrer-Policy", "no-referrer")
        responseHeaders.set("Content-Security-Policy", "default-src 'none'; form-action 'self'; frame-ancestors 'none'")
        val bytes = html.encodeToByteArray()
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private val consent = """
        <!doctype html><html lang="ru"><title>Assister · Тестовый вход</title>
        <h1>Assister · Имитация входа через Google</h1>
        <p>Локальная проверка. Реальный аккаунт Google не используется.</p>
        <form method="post">
        <button formaction="ok">Войти как google@example.invalid</button>
        <button formaction="cancel">Отменить</button>
        <button formaction="error">Проверить ошибку</button>
        </form></html>
    """.trimIndent()
}

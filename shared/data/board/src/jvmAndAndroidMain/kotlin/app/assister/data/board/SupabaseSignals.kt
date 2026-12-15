package app.assister.data.board

import app.assister.core.auth.AccountSyncAccess
import app.assister.core.auth.AssisterAuthConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import okhttp3.*

internal object SupabaseSignals : RevisionSignals {
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).pingInterval(20, TimeUnit.SECONDS).build()
    }

    override fun listen(account: String, access: AccountSyncAccess): Flow<Unit> = flow {
        var backoff = 1_000L
        while (currentCoroutineContext().isActive) {
            try {
                val token = access.tokenFor(account)
                if (!token.isNullOrBlank()) {
                    channel("realtime:sync:$account", token).collect {
                        backoff = 1_000L
                        emit(Unit)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A missing connection does not disable the periodic revision check.
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    private fun channel(topic: String, token: String): Flow<Unit> = callbackFlow {
        val base = AssisterAuthConfig.PROJECT_URL.trimEnd('/')
        require(base.startsWith("https://"))
        val url = "$base/realtime/v1/websocket?apikey=${AssisterAuthConfig.PUBLISHABLE_KEY}&vsn=1.0.0"
        val join = buildJsonObject {
            put("topic", topic)
            put("event", "phx_join")
            put("ref", "1")
            put("join_ref", "1")
            putJsonObject("payload") {
                put("access_token", token)
                putJsonObject("config") {
                    put("private", true)
                    putJsonObject("broadcast") { put("self", false); put("ack", false) }
                }
            }
        }
        val received = MutableStateFlow("0")
        val socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!webSocket.send(join.toString())) close()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val message = parseSignal(text, topic)) {
                    null -> Unit
                    "close" -> close()
                    "revision" -> trySend(Unit)
                    else -> {
                        received.value = message
                        if (message == "1") trySend(Unit)
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { close() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { close() }
        })
        val heartbeat = launch {
            var ref = 1
            while (isActive) {
                delay(20_000)
                if (received.value != ref.toString() ||
                    !socket.send("""{"topic":"phoenix","event":"heartbeat","payload":{},"ref":"${++ref}"}""")) {
                    close()
                    break
                }
            }
        }
        awaitClose {
            heartbeat.cancel()
            socket.cancel()
        }
    }.conflate()
}

internal fun parseSignal(text: String, topic: String): String? {
    val frame = try { Json.parseToJsonElement(text) as? JsonObject } catch (_: IllegalArgumentException) { null } ?: return null
    fun JsonObject.field(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull
    val target = frame.field("topic")
    val payload = frame["payload"] as? JsonObject
    if (target == "phoenix" && frame.field("event") == "phx_reply" && payload?.field("status") == "ok") {
        return frame.field("ref")?.takeIf { (it.toIntOrNull() ?: 0) > 1 }
    }
    if (target != topic) return null
    return when (frame.field("event")) {
        "phx_reply" -> if (payload?.field("status") == "ok") "1" else "close"
        "phx_error", "phx_close" -> "close"
        "broadcast" -> "revision".takeIf { payload?.field("event") == it }
        "system" -> "close".takeIf { payload?.field("status") == "error" }
        else -> null
    }
}

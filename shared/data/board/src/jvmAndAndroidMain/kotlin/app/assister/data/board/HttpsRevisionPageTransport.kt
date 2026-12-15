package app.assister.data.board

import java.io.ByteArrayOutputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fixed endpoint, HTTPS only, bounded response and no redirects or logging. */
internal class HttpsRevisionPageTransport(projectUrl: String, private val publishableKey: String) : RevisionPageTransport, SnapshotPageTransport, OperationTransport {
    private val base = if (projectUrl.isBlank()) null else URI(projectUrl.trimEnd('/')).also {
        require(it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null && it.query == null && it.fragment == null && it.path.isNullOrEmpty())
    }.toString()

    override suspend fun post(body: String, accessToken: String): SyncRpcResponse =
        postRpc("y02_read_changes", body, accessToken)

    override suspend fun postSnapshot(body: String, accessToken: String): SyncRpcResponse =
        postRpc("y04_read_snapshot", body, accessToken)

    override suspend fun postRpc(rpc: String, body: String, accessToken: String): SyncRpcResponse = withContext(Dispatchers.IO) {
        val connection = URI(checkNotNull(base) + "/rest/v1/rpc/" + rpc).toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = "POST"
            connection.setRequestProperty("apikey", publishableKey)
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = ByteArrayOutputStream()
            stream?.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (bytes.size() + count > 8_388_608) {
                        if (status in 200..299) throw RevisionPageTooLarge()
                        error("Revision error response exceeds limit")
                    }
                    bytes.write(buffer, 0, count)
                }
            }
            SyncRpcResponse(status, bytes.toString(Charsets.UTF_8.name()))
        } catch (_: java.io.IOException) {
            throw SyncConnectionFailure()
        } finally {
            connection.disconnect()
        }
    }
}

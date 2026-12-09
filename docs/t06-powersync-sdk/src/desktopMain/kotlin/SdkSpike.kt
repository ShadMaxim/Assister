import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.powersync.PowerSyncDatabase
import com.powersync.connectors.PowerSyncBackendConnector
import com.powersync.connectors.PowerSyncCredentials
import com.powersync.db.schema.Schema
import com.powersync.db.schema.Table
import com.powersync.db.schema.Column
import com.powersync.integrations.room.RoomConnectionPool
import com.powersync.integrations.room.loadPowerSyncExtension
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val BASE = "https://kfypwcxtlcydqnyvdxvk.supabase.co"
private const val KEY = "sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo"
private const val ENDPOINT = "https://6b183dea819a635a44fe2fde.powersync.journeyapps.com"

private fun serverRequest(method: String, path: String, token: String, body: String? = null): String {
    if (method == "PATCH") {
        val request = java.net.http.HttpRequest.newBuilder(java.net.URI.create("$BASE$path"))
            .timeout(java.time.Duration.ofSeconds(15))
            .header("apikey", KEY)
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .method("PATCH", java.net.http.HttpRequest.BodyPublishers.ofString(requireNotNull(body)))
            .build()
        val response = java.net.http.HttpClient.newHttpClient().send(request, java.net.http.HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() in 200..299) { "Test API failed: HTTP ${response.statusCode()}" }
        return response.body()
    }
    val connection = URL("$BASE$path").openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("apikey", KEY)
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "application/json")
        if (body != null) { connection.doOutput = true; connection.outputStream.use { it.write(body.toByteArray()) } }
        check(connection.responseCode in 200..299) { "Test API failed: HTTP ${connection.responseCode}" }
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally { connection.disconnect() }
}

fun main() = runBlocking {
    val token = requireNotNull(System.getenv("ASSISTER_T06_TOKEN"))
    val userId = requireNotNull(System.getenv("ASSISTER_T06_USER"))
    val directory = Files.createTempDirectory("assister-t06-sdk-")
    val schema = Schema(listOf(Table("t06_powersync_cards", listOf(Column.text("owner_id"), Column.text("title"), Column.text("updated_at")))))
    val roomA = Room.databaseBuilder<Database>(name = directory.resolve("a.db").toString()).setDriver(BundledSQLiteDriver().also { it.loadPowerSyncExtension() }).build()
    val roomB = Room.databaseBuilder<Database>(name = directory.resolve("b.db").toString()).setDriver(BundledSQLiteDriver().also { it.loadPowerSyncExtension() }).build()
    val syncA = PowerSyncDatabase.opened(RoomConnectionPool(roomA, schema), this, schema, directory.resolve("a.db").toString(), Logger)
    val syncB = PowerSyncDatabase.opened(RoomConnectionPool(roomB, schema), this, schema, directory.resolve("b.db").toString(), Logger)
    val localId = UUID.randomUUID().toString()
    val rejectedId = UUID.randomUUID().toString()
    val rejectionReceived = kotlinx.coroutines.CompletableDeferred<Unit>()
    val firstAccepted = kotlinx.coroutines.CompletableDeferred<Unit>()
    val retrySucceeded = kotlinx.coroutines.CompletableDeferred<Unit>()
    var simulateLoss = true
    val connector = object : PowerSyncBackendConnector() {
        override suspend fun fetchCredentials() = PowerSyncCredentials(ENDPOINT, token, userId)
        override suspend fun uploadData(database: PowerSyncDatabase) {
            val tx = database.getNextCrudTransaction() ?: return
            check(tx.crud.size == 1) { "Unexpected number of operations" }
            val op = tx.crud.single()
            check(op.table == "t06_powersync_cards" && op.op.name == "PUT") { "Unexpected operation" }
            if (op.id == rejectedId) {
                val invalid = buildJsonObject { put("p_id", op.id); put("p_title", kotlinx.serialization.json.JsonNull) }.toString()
                try {
                    serverRequest("POST", "/rest/v1/rpc/t06_powersync_test_create", token, invalid)
                    error("Server accepted invalid title")
                } catch (e: IllegalStateException) {
                    if (e.message?.contains("HTTP 400") == true) rejectionReceived.complete(Unit)
                    throw e
                }
            }
            check(op.id == localId) { "Unexpected ID" }
            val title = requireNotNull(op.opData?.get("title"))
            val body = buildJsonObject { put("p_id", op.id); put("p_title", title) }.toString()
            val result = Json.parseToJsonElement(serverRequest("POST", "/rest/v1/rpc/t06_powersync_test_create", token, body)).jsonPrimitive.content
            if (simulateLoss) {
                check(result == "accepted")
                simulateLoss = false
                firstAccepted.complete(Unit)
                throw java.io.IOException("Simulated lost response")
            }
            check(result == "duplicate") { "Retry was not recognized" }
            tx.complete(null)
            retrySucceeded.complete(Unit)
        }
    }
    val remoteId = UUID.randomUUID().toString()
    var created = false
    var clientAClosed = false
    try {
        val row = buildJsonObject { put("id", remoteId); put("owner_id", userId); put("title", "T06 SDK server row") }.toString()
        serverRequest("POST", "/rest/v1/t06_powersync_cards", token, row)
        created = true
        syncA.connect(connector); syncB.connect(connector)
        withTimeout(45000) { syncA.waitForFirstSync(); syncB.waitForFirstSync() }
        suspend fun awaitRow(db: PowerSyncDatabase, rowId: String) = withTimeout(45000) {
            while (true) {
                val rows = db.getAll("SELECT id FROM t06_powersync_cards WHERE id = ?", listOf(rowId)) { it.getString(0).orEmpty() }
                if (rows.contains(rowId)) break
                kotlinx.coroutines.delay(250)
            }
        }
        awaitRow(syncA, remoteId); awaitRow(syncB, remoteId)
        println("T06_SDK_TWO_CLIENTS_READ_OK")
        syncA.disconnect(); syncB.disconnect()
        syncA.execute("INSERT INTO t06_powersync_cards (id, owner_id, title, updated_at) VALUES (?, ?, ?, ?)", listOf(localId, userId, "T06 local only", "2026-12-08T00:00:00Z"))
        val tx = checkNotNull(syncA.getNextCrudTransaction())
        check(tx.crud.any { it.id == localId && it.table == "t06_powersync_cards" && it.op.name == "PUT" })
        println("T06_SDK_LOCAL_QUEUE_OK")
        syncA.connect(connector); syncB.connect(connector)
        withTimeout(45000) { firstAccepted.await() }
        awaitRow(syncB, localId)
        syncA.disconnect()
        checkNotNull(syncA.getNextCrudTransaction())
        syncA.connect(connector)
        withTimeout(45000) { retrySucceeded.await() }
        syncA.disconnect()
        check(syncA.getNextCrudTransaction() == null) { "Queue was not acknowledged" }
        val different = buildJsonObject { put("p_id", localId); put("p_title", "different") }.toString()
        val conflict = Json.parseToJsonElement(serverRequest("POST", "/rest/v1/rpc/t06_powersync_test_create", token, different)).jsonPrimitive.content
        check(conflict == "conflict") { "Different payload was not rejected" }
        println("T06_LOST_RESPONSE_RETRY_OK")
        val update = buildJsonObject { put("title", "T06 changed while disconnected") }.toString()
        serverRequest("PATCH", "/rest/v1/t06_powersync_cards?id=eq.$remoteId", token, update)
        suspend fun title(db: PowerSyncDatabase): String? = db.getOptional(
            "SELECT title FROM t06_powersync_cards WHERE id = ?", listOf(remoteId)
        ) { it.getString(0).orEmpty() }
        withTimeout(45000) {
            while (title(syncB) != "T06 changed while disconnected") kotlinx.coroutines.delay(250)
        }
        check(title(syncA) == "T06 SDK server row") { "Disconnected client changed unexpectedly" }
        syncA.connect(connector)
        withTimeout(45000) {
            while (title(syncA) != "T06 changed while disconnected") kotlinx.coroutines.delay(250)
        }
        syncA.disconnect(); syncB.disconnect()
        println("T06_SDK_MANUAL_RECONNECT_OK")
        syncA.execute("INSERT INTO t06_powersync_cards (id, owner_id, title, updated_at) VALUES (?, ?, ?, ?)", listOf(rejectedId, userId, "T06 rejected operation", "2026-12-08T00:00:00Z"))
        syncA.connect(connector)
        withTimeout(45000) { rejectionReceived.await() }
        syncA.disconnect()
        val rejected = checkNotNull(syncA.getNextCrudTransaction())
        check(rejected.crud.any { it.id == rejectedId }) { "Rejected operation was lost" }
        println("T06_SDK_SERVER_REJECTION_QUEUED_OK")
        syncA.close(); roomA.close(); clientAClosed = true
        val reopenedRoom = Room.databaseBuilder<Database>(name = directory.resolve("a.db").toString()).setDriver(BundledSQLiteDriver().also { it.loadPowerSyncExtension() }).build()
        val reopened = PowerSyncDatabase.opened(RoomConnectionPool(reopenedRoom, schema), this, schema, directory.resolve("a.db").toString(), Logger)
        try {
            val pending = checkNotNull(reopened.getNextCrudTransaction())
            check(pending.crud.any { it.id == rejectedId }) { "Rejected operation was lost after restart" }
            println("T06_SDK_QUEUE_RESTART_OK")
        } finally { reopened.close(); reopenedRoom.close() }
    } finally {
        try {
            serverRequest("DELETE", "/rest/v1/t06_powersync_cards?id=eq.$localId", token)
            if (created) serverRequest("DELETE", "/rest/v1/t06_powersync_cards?id=eq.$remoteId", token)
            println("T06_SERVER_ROWS_CLEANED")
        }
        finally { if (!clientAClosed) { syncA.close(); roomA.close() }; syncB.close(); roomB.close(); directory.toFile().deleteRecursively() }
    }
}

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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val ISO_BASE = "https://kfypwcxtlcydqnyvdxvk.supabase.co"
private const val ISO_KEY = "sb_publishable_QcKVbyAIOe7vXdwB1E5hEg_QCk8X9Lo"
private const val ISO_ENDPOINT = "https://6b183dea819a635a44fe2fde.powersync.journeyapps.com"

private fun request(method: String, path: String, token: String, body: String? = null) {
    val c = URL("$ISO_BASE$path").openConnection() as HttpURLConnection
    try {
        c.requestMethod = method; c.connectTimeout = 10000; c.readTimeout = 15000
        c.setRequestProperty("apikey", ISO_KEY); c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Type", "application/json")
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        check(c.responseCode in 200..299) { "Test API failed: HTTP ${c.responseCode}" }
    } finally { c.disconnect() }
}

fun main(args: Array<String>) = runBlocking {
    val tokenA = requireNotNull(System.getenv("ASSISTER_T06_TOKEN")); val userA = requireNotNull(System.getenv("ASSISTER_T06_USER"))
    val tokenB = requireNotNull(System.getenv("ASSISTER_T06_TOKEN_B")); val userB = requireNotNull(System.getenv("ASSISTER_T06_USER_B"))
    check(userA != userB) { "Two different test accounts required" }
    val dir = Files.createTempDirectory("assister-t06-iso-")
    val schema = Schema(listOf(Table("t06_powersync_cards", listOf(Column.text("owner_id"), Column.text("title"), Column.text("updated_at")))))
    val roomA = Room.databaseBuilder<Database>(name = dir.resolve("a.db").toString()).setDriver(BundledSQLiteDriver().also { it.loadPowerSyncExtension() }).build()
    val roomB = Room.databaseBuilder<Database>(name = dir.resolve("b.db").toString()).setDriver(BundledSQLiteDriver().also { it.loadPowerSyncExtension() }).build()
    val syncA = PowerSyncDatabase.opened(RoomConnectionPool(roomA, schema), this, schema, dir.resolve("a.db").toString(), Logger)
    val syncB = PowerSyncDatabase.opened(RoomConnectionPool(roomB, schema), this, schema, dir.resolve("b.db").toString(), Logger)
    fun connector(token: String, user: String) = object : PowerSyncBackendConnector() {
        override suspend fun fetchCredentials() = PowerSyncCredentials(ISO_ENDPOINT, token, user)
        override suspend fun uploadData(database: PowerSyncDatabase) = Unit
    }
    val idA = UUID.randomUUID().toString(); val idB = UUID.randomUUID().toString()
    var createdA = false; var createdB = false
    try {
        request("POST", "/rest/v1/t06_powersync_cards", tokenA, buildJsonObject { put("id", idA); put("owner_id", userA); put("title", "T06 account A") }.toString()); createdA = true
        request("POST", "/rest/v1/t06_powersync_cards", tokenB, buildJsonObject { put("id", idB); put("owner_id", userB); put("title", "T06 account B") }.toString()); createdB = true
        syncA.connect(connector(tokenA, userA)); syncB.connect(connector(tokenB, userB))
        withTimeout(45000) { syncA.waitForFirstSync(); syncB.waitForFirstSync() }
        suspend fun ids(db: PowerSyncDatabase): List<String> = db.getAll("SELECT id FROM t06_powersync_cards WHERE id IN (?, ?)", listOf(idA, idB)) { it.getString(0).orEmpty() }
        withTimeout(45000) { while (!ids(syncA).contains(idA) || !ids(syncB).contains(idB)) kotlinx.coroutines.delay(250) }
        check(ids(syncA) == listOf(idA) && ids(syncB) == listOf(idB)) { "Cross-account data exposure" }
        println("T06_SDK_ACCOUNT_ISOLATION_OK")
    } finally {
        try {
            if (createdA) request("DELETE", "/rest/v1/t06_powersync_cards?id=eq.$idA", tokenA)
            if (createdB) request("DELETE", "/rest/v1/t06_powersync_cards?id=eq.$idB", tokenB)
            println("T06_ISOLATION_ROWS_CLEANED")
        } finally { syncA.close(); syncB.close(); roomA.close(); roomB.close(); dir.toFile().deleteRecursively() }
    }
}

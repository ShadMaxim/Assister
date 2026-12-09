import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.powersync.PowerSyncDatabase
import com.powersync.db.schema.RawTable
import com.powersync.db.schema.RawTableSchema
import com.powersync.db.schema.Schema
import com.powersync.integrations.room.RoomConnectionPool
import com.powersync.integrations.room.loadPowerSyncExtension
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import java.nio.file.Files

fun main() = runBlocking {
    val path = Files.createTempDirectory("assister-t05-").resolve("test.db").toString()
    val table = RawTable(name = "Task", schema = RawTableSchema())
    val schema = Schema(listOf(table))
    suspend fun open(): Pair<Database, PowerSyncDatabase> {
        val db = Room.databaseBuilder<Database>(name = path)
            .setDriver(BundledSQLiteDriver().also { it.loadPowerSyncExtension() }).build()
        val pool = RoomConnectionPool(db, schema)
        val sync = PowerSyncDatabase.opened(pool, this, schema, path, Logger)
        sync.getPowerSyncVersion()
        return db to sync
    }
    var (db, sync) = open()
    for (write in listOf("INSERT", "UPDATE", "DELETE")) {
        sync.execute("SELECT powersync_create_raw_table_crud_trigger(?, ?, ?)", listOf(table.jsonDescription(), "task_$write", write))
    }
    val events = Channel<Task?>(Channel.UNLIMITED)
    val observer = launch { db.tasks().watch("one").collect { events.send(it) } }
    check(withTimeout(10000) { events.receive() } == null)
    db.tasks().commitPair()
    check(withTimeout(10000) { events.receive() }?.title == "final")
    observer.cancelAndJoin()
    try {
        db.tasks().rollback()
    } catch (e: IllegalStateException) { check(e.message == "rollback") }
    sync.close()
    db.close()
    val reopened = open()
    db = reopened.first
    sync = reopened.second
    val transaction = checkNotNull(sync.getNextCrudTransaction())
    println("TRANSACTION: $transaction")
    val batch = checkNotNull(sync.getCrudBatch())
    check(batch.crud.size == 2 && !batch.hasMore)
    check(transaction.crud.size == 2)
    check(transaction.crud.map { it.op.name } == listOf("PUT", "PATCH"))
    check(transaction.crud.all { it.id == "one" && it.table == "Task" && it.transactionId == transaction.transactionId })
    check(transaction.crud[0].opData.toString().contains("initial"))
    check(transaction.crud[1].opData.toString().contains("final"))
    check(db.tasks().watch("one").first()?.title == "final")
    sync.close()
    db.close()
    println("T05_OK")
}

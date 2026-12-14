package app.assister.data.board

import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.serialization.json.jsonObject

/** Called only after the profile has stopped accepting edits and network requests. */
internal class DiscardPendingEdits(database: AssisterDatabase, private val clock: Clock) {
    private val dao = database.syncDownloadDao()
    private val board = database.boardDao()
    private val queue = database.syncQueueDao()

    suspend fun discard(cloud: DatabaseProfile.Cloud, ids: Set<String>, clear: suspend () -> Boolean): Boolean {
        val account = Uuid.parse(cloud.accountId).toString()
        var committed = false
        try {
            dao.write {
                val space = cloud.workspaceId?.let { Uuid.parse(it).toString() } ?: board.meta("sync.workspace") ?: "unresolved"
                check(board.meta("sync.account") == account)
                val packets = queue.outstandingForExit(account)
                if (packets.map { it.operationId }.toSet() != ids || packets.any { it.workspaceId != space }) return@write
                val operations = packets.map(::OperationUpload)
                val projection = DownloadProjection(dao, board, space, clock.now().toEpochMilliseconds())
                val targets = operations.flatMapTo(mutableSetOf()) { it.targets }
                for (operation in operations) {
                    if (operation.rpc == "y01_delete_project") targets += dao.projectChildren(operation.params.text("p_project"))
                }
                // Restore server values even when a server receipt was lost during upload.
                val restored = mutableSetOf<String>()
                for (entity in DownloadEntity.entries) {
                    for (chunk in targets.chunked(100)) {
                        for (row in dao.confirmedRows(entity.wireName, chunk)) {
                            projection.apply(row)
                            restored += row.entityId
                        }
                    }
                }
                val created = mutableSetOf<String>()
                for (operation in operations.asReversed()) {
                    val p = operation.params
                    suspend fun remove(id: String, delete: suspend (String) -> Unit) {
                        if (id !in restored && created.add(id)) delete(id)
                    }
                    when (operation.rpc) {
                        "y01_create_project" -> {
                            for (column in p.arrayAt("p_columns")) remove(column.jsonObject.text("id"), dao::removeColumn)
                            remove(p.text("p_id"), dao::removeProject)
                        }
                        "y01_create_column" -> remove(p.text("p_id"), dao::removeColumn)
                        "y01_create_card" -> remove(p.text("p_card"), dao::removeCard)
                        "y01_create_comment" -> remove(p.text("p_id"), dao::removeComment)
                        "y01_create_recurring_instance" -> {
                            for (item in p.arrayAt("p_items")) remove(item.jsonObject.text("id"), dao::removeItem)
                            remove(p.objectAt("p_snapshot").text("id"), dao::removeCard)
                        }
                        "y01_checklist" -> if (p.text("p_action") == "create") remove(p.text("p_item"), dao::removeItem)
                        "y01_card_link" -> if (p.text("p_action") == "create") remove(p.text("p_link"), dao::removeLink)
                        "y01_create_and_assign_label" -> {
                            remove(p.text("p_link"), dao::removeAssignment)
                            remove(p.text("p_label"), dao::removeLabel)
                        }
                        "y01_assign_label" -> if (p.flag("p_assigned")) remove(p.text("p_link"), dao::removeAssignment)
                        "y01_set_account_time_zone" -> if (space !in restored) {
                            projection.setTimeZone(cloud.initialTimeZone ?: p.text("p_current"), null, null)
                            restored += space
                        }
                    }
                }
                // Never drop a packet if a pre-existing object's original value is unavailable.
                check(targets.all { it in restored || it in created })
                projection.refreshSearch()
                board.refreshDownloadedSearchRows(created, created)
                if (board.meta(IMPORT_KEY) in ids) board.saveMetas(mapOf(IMPORT_KEY to null), emptyList())
                for (entity in created) queue.discardCreatedHistory(entity)
                for ((index, packet) in packets.withIndex()) {
                    val id = packet.operationId
                    queue.discardConflict(account, space, id)
                    val history = board.meta("sync.history.$id")?.split(',') ?: listOf(id)
                    for (entry in history) queue.discardHistory(entry)
                    queue.forgetPacketHistory(id)
                    for (target in operations[index].targets) queue.discardUndo(target, packet.createdAt)
                    check(queue.discardPacket(account, space, id) == 1)
                }
                if (!clear()) throw CredentialsRetained()
                committed = true
            }
        } catch (_: CredentialsRetained) {
            return false
        }
        return committed
    }

    private class CredentialsRetained : Exception()
}

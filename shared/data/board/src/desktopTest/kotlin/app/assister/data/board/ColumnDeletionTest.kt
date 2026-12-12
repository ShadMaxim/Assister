package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.SyncQueueEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import app.assister.domain.api.model.ColumnKind
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class ColumnDeletionTest {
    @Test fun movesCardsInOrderAndKeepsArchivedCardAfterReopen() = runTest {
        val dir = Files.createTempDirectory("assister-delete-column")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            repo.addColumn(project, "На проверке")
            val board = assertNotNull(repo.observeBoard(project).first())
            val later = board.columns.single { it.kind == ColumnKind.Later }
            val custom = board.columns.single { it.kind == ColumnKind.Custom }
            repo.addCard(later.id, "Уже в Позже")
            repo.addCard(custom.id, "Первая")
            repo.addCard(custom.id, "В архиве")
            repo.addCard(custom.id, "Последняя")
            val original = assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == custom.id }.cards
            val archive = original[1]
            val collision = db.boardDao().operationsFor(archive.id.value).single()
            assertFalse(repo.deleteCustomColumn(later.id))
            assertFailsWith<Exception> {
                db.boardDao().deleteCustomColumn(custom.id.value, 42, SortKeys::after, { _, _, _ -> listOf(collision) }, collision)
            }
            assertEquals(original.map { it.id }, assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == custom.id }.cards.map { it.id })
            assertEquals(listOf("Уже в Позже"), assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == later.id }.cards.map { it.title })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.prepareStatement("UPDATE cards SET archived_week_start='2026-11-16', deadline='2026-12-01', carry_count=3, description='сохранить' WHERE id=?").use { st ->
                    st.setString(1, archive.id.value); assertEquals(1, st.executeUpdate())
                }
            }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val account = "51000000-0000-4000-8000-000000000001"
            val workspace = "61000000-0000-4000-8000-000000000001"
            assertTrue(repo.deleteCustomColumnWithSyncPacket(custom.id, account, workspace))
            val packetBeforeReopen = db.syncQueueDao().forWorkspace(account, workspace).single()
            val queuedMoves = Json.parseToJsonElement(packetBeforeReopen.payload).jsonObject.getValue("params").jsonObject.getValue("p_moves").jsonArray
            assertEquals(original.map { it.id.value }, queuedMoves.map { it.jsonObject.getValue("id").jsonPrimitive.content })
            assertFalse(repo.deleteCustomColumn(custom.id))
            val result = assertNotNull(repo.observeBoard(project).first())
            assertTrue(result.columns.none { it.id == custom.id })
            val remaining = result.columns.single { it.id == later.id }.cards
            assertEquals(listOf("Уже в Позже", "Первая", "Последняя"), remaining.map { it.title })
            assertEquals(listOf(original[0].id, original[2].id), remaining.drop(1).map { it.id })
            assertEquals(1, db.boardDao().operationsFor(custom.id.value).count { it.action == OperationAction.DELETE })
            for (card in original) {
                val changes = db.boardDao().operationsFor(card.id.value).filter { it.action == OperationAction.SET }
                assertEquals(setOf("column_id", "sort_key"), changes.map { it.field }.toSet())
                assertEquals(later.id.value, changes.single { it.field == "column_id" }.value)
            }
            db.close()
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertEquals(remaining.map { it.id }, assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == later.id }.cards.map { it.id })
            assertEquals(packetBeforeReopen, db.syncQueueDao().forWorkspace(account, workspace).single())
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.prepareStatement("SELECT column_id,archived_week_start,deadline,carry_count,description,deleted_at FROM cards WHERE id=?").use { st ->
                    st.setString(1, archive.id.value)
                    st.executeQuery().use { rs ->
                        assertTrue(rs.next()); assertEquals(later.id.value, rs.getString(1)); assertEquals("2026-11-16", rs.getString(2))
                        assertEquals("2026-12-01", rs.getString(3)); assertEquals(3, rs.getInt(4)); assertEquals("сохранить", rs.getString(5))
                        assertEquals(null, rs.getObject(6))
                    }
                }
            }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun deletionPacketCapturesMovesAndRollsBackOnQueueCollision() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val account = "51000000-0000-4000-8000-000000000001"
            val workspace = "61000000-0000-4000-8000-000000000001"
            val project = repo.createProject("Проект")
            repo.addColumn(project, "Колонка")
            val board = assertNotNull(repo.observeBoard(project).first())
            val source = board.columns.single { it.kind == ColumnKind.Custom }
            val later = board.columns.single { it.kind == ColumnKind.Later }
            repo.addCard(source.id, "Первая")
            repo.addCard(source.id, "Вторая")
            val cards = assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == source.id }.cards
            val historyBefore = cards.associate { it.id to db.boardDao().operationsFor(it.id.value) }
            val existing = SyncQueueEntity(operationId = "collision", accountId = account, workspaceId = workspace,
                protocolVersion = 1, payload = "existing", state = "pending", createdAt = 1)
            db.syncQueueDao().enqueue(existing)
            val deletion = OperationEntity("delete-attempt", "column", source.id.value, "delete", null, null, 2, null)
            assertFailsWith<Exception> {
                db.boardDao().deleteCustomColumn(source.id.value, 2, SortKeys::after,
                    { card, target, key -> listOf(
                        OperationEntity("move-" + card.id, "card", card.id, "set", "column_id", target, 2, null),
                        OperationEntity("sort-" + card.id, "card", card.id, "set", "sort_key", key, 2, null),
                    ) }, deletion, { _, _ -> existing })
            }
            assertEquals(cards.map { it.id }, assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == source.id }.cards.map { it.id })
            cards.forEach { assertEquals(historyBefore.getValue(it.id), db.boardDao().operationsFor(it.id.value)) }
            assertEquals(listOf("existing"), db.syncQueueDao().forWorkspace(account, workspace).map { it.payload })
            assertFailsWith<IllegalArgumentException> { repo.deleteCustomColumnWithSyncPacket(source.id, "invalid", workspace) }
            assertTrue(repo.deleteCustomColumnWithSyncPacket(source.id, account, workspace))
            val packets = db.syncQueueDao().forWorkspace(account, workspace)
            assertEquals(2, packets.size)
            val packet = packets.last()
            var sentParams = ""
            val client = SyncColumnDeleteClient(SyncColumnDeleteTransport { body, _ -> sentParams = body; SyncRpcResponse(200, "\"accepted\"") })
            assertEquals(SyncSendResult.Accepted, client.send(packet, SyncCredentials(account, "token")))
            assertEquals(packet.operationId, Json.parseToJsonElement(sentParams).jsonObject.getValue("p_operation").jsonPrimitive.content)
            val body = Json.parseToJsonElement(packet.payload).jsonObject
            val params = body.getValue("params").jsonObject
            assertEquals("y01_delete_column", body.getValue("rpc").jsonPrimitive.content)
            assertEquals(workspace, params.getValue("p_workspace").jsonPrimitive.content)
            assertEquals(packet.operationId, params.getValue("p_operation").jsonPrimitive.content)
            assertEquals(source.id.value, params.getValue("p_column").jsonPrimitive.content)
            assertEquals(later.id.value, params.getValue("p_target").jsonPrimitive.content)
            val moves = params.getValue("p_moves").jsonArray.map { it.jsonObject }
            assertEquals(cards.map { it.id.value }, moves.map { it.getValue("id").jsonPrimitive.content })
            cards.zip(moves).forEach { (card, move) ->
                val sort = db.boardDao().operationsFor(card.id.value).last { it.field == "sort_key" }.value
                assertEquals(sort, move.getValue("sort_key").jsonPrimitive.content)
            }
            assertFalse(repo.deleteCustomColumnWithSyncPacket(source.id, account, workspace))
            assertEquals(2, db.syncQueueDao().forWorkspace(account, workspace).size)
        } finally { db.close() }
    }

    @Test fun emptyCustomColumnCanBeDeletedAndSystemColumnsRemainProtected() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val id = repo.createProject("Проект")
            repo.addColumn(id, "Пустая")
            val board = assertNotNull(repo.observeBoard(id).first())
            val custom = board.columns.single { it.kind == ColumnKind.Custom }
            board.columns.filter { it.kind != ColumnKind.Custom }.forEach { assertFalse(repo.deleteCustomColumn(it.id)) }
            val later = board.columns.single { it.kind == ColumnKind.Later }
            assertTrue(repo.renameColumn(later.id, "Отложено"))
            assertTrue(repo.deleteCustomColumn(custom.id))
            assertFalse(repo.deleteCustomColumn(custom.id))
            assertEquals(listOf(ColumnKind.CurrentWeek, ColumnKind.NextWeek, ColumnKind.Later),
                assertNotNull(repo.observeBoard(id).first()).columns.map { it.kind })
        } finally { db.close() }
    }

    @Test fun absentLaterColumnLeavesSourceAndCardsUntouched() = runTest {
        val dir = Files.createTempDirectory("assister-delete-no-later")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open(); var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            repo.addColumn(project, "Колонка")
            val board = assertNotNull(repo.observeBoard(project).first())
            val later = board.columns.single { it.kind == ColumnKind.Later }
            val custom = board.columns.single { it.kind == ColumnKind.Custom }
            repo.addCard(custom.id, "Остаться")
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.prepareStatement("UPDATE board_columns SET deleted_at=1 WHERE id=?").use { st -> st.setString(1, later.id.value); st.executeUpdate() }
            }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFalse(repo.deleteCustomColumn(custom.id))
            assertEquals("Остаться", assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == custom.id }.cards.single().title)
            assertEquals(0, db.boardDao().operationsFor(custom.id.value).count { it.action == OperationAction.DELETE })
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}

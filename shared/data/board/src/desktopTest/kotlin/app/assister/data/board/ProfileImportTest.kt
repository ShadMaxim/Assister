package app.assister.data.board

import app.assister.core.auth.AccountController
import app.assister.core.auth.AccountStatus
import app.assister.core.auth.AccountSyncAccess
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.core.database.buildAssisterDatabase
import app.assister.core.database.entity.*
import app.assister.core.platform.AppDirectories
import app.assister.domain.api.model.ImportAction
import app.assister.domain.api.model.ImportResult
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

internal class ImportFixture : AutoCloseable {
    private val dir = Files.createTempDirectory("assister-h07").toFile()
    private val paths = object : AppDirectories {
        override val databaseFile = dir.resolve("local.db").absolutePath
        override fun cloudDatabaseFile(accountId: String) = dir.resolve("$accountId.db").absolutePath
        override val prototypeFile: String? = null
    }
    val status = MutableStateFlow<AccountStatus>(AccountStatus.SignedIn(AccountA, "a@example.org"))
    private val session = object : AccountController {
        override val status = this@ImportFixture.status
        override fun signIn(email: String, password: String) = Unit
        override fun signOut(scope: app.assister.core.auth.SignOutScope) = Unit
    }
    val profile = DatabaseProfile.Cloud(AccountA, WorkspaceA)
    fun cloud() = buildAssisterDatabase(paths.cloudDatabaseFile(AccountA), downloadDispatchers().io)
    fun importer(db: AssisterDatabase) =
        RoomProfileImportRepository(db, profile, paths, session, downloadDispatchers(), FixedClock())

    suspend fun source(seed: Boolean = false) = buildAssisterDatabase(paths.databaseFile, downloadDispatchers().io).let { db ->
        try {
            if (seed) {
                val dao = db.syncDownloadDao()
                dao.put(ProjectEntity("h-project", "Дом", "p", false, createdAt = 1, updatedAt = 1, deletedAt = null))
                dao.put(ColumnEntity("h-column", "h-project", "Сейчас", "current_week", "a", 1, 1, null))
                val card = CardEntity("h-card", "h-column", "Чай", "Текст", "a", true, 3, null, 2, "2024-01-01", 1, 3, null, "k")
                dao.put(card)
                dao.put(card.copy(id = "h-inbox", columnId = null, isDone = false, doneAt = null, archivedWeekStart = null, archivedSortKey = null))
                dao.put(CardCommentEntity("h-comment", card.id, "Важно", "local", 1, 2, null))
                dao.put(ChecklistItemEntity("h-item", card.id, "Вода", "a", true, 1, 2, null))
                dao.put(LabelEntity("h-label", "Чай", "чай", 1, 2, null))
                dao.put(CardLabelEntity("h-tag", card.id, "h-label", 1, 2, null))
                dao.put(CardLinkEntity("h-link", card.id, "Сайт", "https://example.org", "a", 1, 2, null))
                val week = ClosedWeekEntity("2024-01-01", 100, 1, 0, 0)
                db.boardDao().confirmWeek(week,
                    listOf(ClosedWeekProjectEntity(week.weekStart, "h-project", 1, 0, 0)),
                    listOf(WeekSummaryCardEntity(week.weekStart, card.id, card.title, "Дом", 2, 0)))
            }
            db.profileExportDao().snapshot().importSnapshot()
        } finally {
            db.close()
        }
    }

    override fun close() { dir.deleteRecursively() }
}

class ProfileImportTest {
    @Test fun confirmIsLocalDurableAndBoundToTheAccount() = runBlocking {
        ImportFixture().use { fixture ->
            val db = fixture.cloud()
            val source = fixture.source(true)
            try {
                val importer = fixture.importer(db)
                suspend fun preview() = assertEquals(ImportResult.Preview(listOf("Дом"), 2, 1), importer.prepare(ImportAction.Preview))
                preview()
                importer.prepare(ImportAction.Cancel)
                assertFails { importer.prepare(ImportAction.Confirm) }
                preview()
                val status = fixture.status
                val original = status.value
                status.value = AccountStatus.SignedIn(AccountB, "b@example.org")
                assertFails { importer.prepare(ImportAction.Confirm) }
                assertTrue(db.syncQueueDao().forWorkspace(AccountA, WorkspaceA).isEmpty())
                status.value = original
                preview()
                assertEquals(ImportResult.Queued, importer.prepare(ImportAction.Confirm))
                assertFails { importer.prepare(ImportAction.Confirm) }
                assertNull(db.syncDownloadDao().card("h-card"))
            } finally { db.close() }
            val reopened = fixture.cloud()
            try {
                val row = reopened.syncQueueDao().forWorkspace(AccountA, WorkspaceA).single()
                assertEquals("pending", row.state)
                assertEquals(row.operationId, reopened.boardDao().meta(IMPORT_KEY))
                assertTrue(OperationUpload(row).isImport)
                assertTrue(reopened.syncQueueDao().forWorkspace(AccountB, WorkspaceB).isEmpty())
                assertFails { fixture.importer(reopened).prepare(ImportAction.Preview) }
                val editor = fixture.importer(reopened)
                assertFails { editor.prepare(ImportAction.DiscardRejected) }
                reopened.syncQueueDao().markRejected(AccountA, WorkspaceA, row.operationId, "conflict")
                editor.prepare(ImportAction.DiscardRejected)
                assertNull(reopened.boardDao().meta(IMPORT_KEY))
                assertNull(reopened.syncQueueDao().findByOperationId(row.operationId))
                assertEquals(source, fixture.source())
            } finally { reopened.close() }
        }
    }
}

internal suspend fun verifyImportThroughHttps(transport: HttpsRevisionPageTransport, other: AssisterDatabase, pull: ProfileRevisionDownload) {
    ImportFixture().use { fixture ->
        val source = fixture.source(true)
        val access = AccountSyncAccess { "fixture-token-a" }
        fun client(db: AssisterDatabase, sender: OperationTransport): ProfileSyncCoordinator {
            val reader = ProfileRevisionDownload(fixture.profile, db, FixedClock(), downloadDispatchers(), access,
                RevisionPageClient(transport), SnapshotPageClient(transport))
            return ProfileSyncCoordinator(fixture.profile, db, FixedClock(), reader, access, sender)
        }
        val first = fixture.cloud()
        try {
            val importer = fixture.importer(first)
            importer.prepare(ImportAction.Preview)
            importer.prepare(ImportAction.Confirm)
            val lost = client(first) { rpc, body, token ->
                assertEquals(IMPORT_RPC, rpc)
                assertEquals("\"accepted\"", transport.postRpc(rpc, body, token).body)
                throw SyncConnectionFailure()
            }.synchronize()
            assertEquals(BoardDownloadResult.Failure.Offline, lost.failure)
            assertEquals(1, lost.pending)
            assertNull(other.syncDownloadDao().card("h-card"))
        } finally { first.close() }
        val second = fixture.cloud()
        try {
            val report = client(second, transport).synchronize()
            assertEquals(1, report.accepted, report.toString())
            assertEquals("accepted", second.boardDao().meta(IMPORT_KEY))
            assertIs<BoardDownloadResult.UpToDate>(pull.download())
            for (db in listOf(other, second)) {
                val actual = db.profileExportDao().snapshot().importSnapshot()
                for ((key, rows) in source) {
                    for (row in rows as kotlinx.serialization.json.JsonArray) {
                        assertTrue(row in (actual.getValue(key) as kotlinx.serialization.json.JsonArray), "$key missing $row")
                    }
                }
            }
            assertEquals(source, fixture.source())
        } finally { second.close() }
    }
}

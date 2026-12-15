package app.assister.core.database.dao

import app.assister.core.database.CardConflictEntity
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Transaction
import androidx.room3.Query
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.database.entity.SyncSessionEntity
import kotlinx.coroutines.flow.Flow

data class SyncObjectName(val id: String, val title: String)

/** Хранилище пакетов. Транспорт и преобразование старой истории сюда не подключены. */
@Dao
abstract class SyncQueueDao {
    @Query("SELECT COALESCE(MAX(sequence), 0) FROM sync_queue WHERE account_id=:owner AND workspace_id=:space AND state='pending'")
    abstract fun pendingTail(owner: String, space: String): Flow<Long>

    @Query("SELECT * FROM sync_queue WHERE account_id=:owner AND state IN ('pending','rejected') ORDER BY sequence")
    abstract suspend fun outstandingForExit(owner: String): List<SyncQueueEntity>

    @Query("DELETE FROM sync_queue WHERE account_id=:owner AND workspace_id=:space AND operation_id=:id AND state IN ('pending','rejected')")
    abstract suspend fun discardPacket(owner: String, space: String, id: String): Int

    @Query("DELETE FROM card_conflicts WHERE account=:owner AND workspace=:space AND operationId=:id")
    abstract suspend fun discardConflict(owner: String, space: String, id: String)

    @Query("DELETE FROM operations WHERE entity_id=:entity AND synced_at IS NULL AND id NOT LIKE 'provisional:%'")
    abstract suspend fun discardCreatedHistory(entity: String)

    @Query("DELETE FROM undo_actions WHERE card_id=:card AND created_at=:created")
    abstract suspend fun discardUndo(card: String, created: Long)

    @Query("DELETE FROM meta WHERE key='sync.history.' || :id")
    abstract suspend fun forgetPacketHistory(id: String)

    @Query("DELETE FROM operations WHERE id=:id AND synced_at IS NULL")
    abstract suspend fun discardHistory(id: String)

    @Insert
    protected abstract suspend fun insertConflict(row: CardConflictEntity)

    @Transaction
    open suspend fun rejectDeleted(row: CardConflictEntity) {
        check(markRejected(row.account, row.workspace, row.operationId, "card_deleted") == 1)
        insertConflict(row)
    }

    @Transaction
    open suspend fun rejectWeek(row: CardConflictEntity) {
        check(markRejected(row.account, row.workspace, row.operationId, "week_closed") == 1)
        insertConflict(row)
    }

    @Query("UPDATE sync_queue SET state='resolved' WHERE account_id=:owner AND workspace_id=:space " +
        "AND operation_id=:id AND state='rejected' AND failure_code='week_closed'")
    abstract suspend fun resolveWeek(owner: String, space: String, id: String): Int

    @Query("UPDATE card_conflicts SET suggestedWeek=:week, seen=0 WHERE operationId=:id")
    abstract suspend fun refreshWeek(id: String, week: String)

    @Query("SELECT * FROM card_conflicts WHERE account=:owner AND workspace=:space")
    abstract fun conflicts(owner: String, space: String): Flow<List<CardConflictEntity>>

    @Query("SELECT * FROM card_conflicts WHERE account=:owner AND workspace=:space AND operationId=:id")
    abstract suspend fun conflict(owner: String, space: String, id: String): CardConflictEntity?

    @Query("UPDATE card_conflicts SET seen=1, createdId=coalesce(createdId,:created) " +
        "WHERE account=:owner AND workspace=:space AND operationId=:id")
    abstract suspend fun finish(owner: String, space: String, id: String, created: String?): Int

    @Query("SELECT * FROM sync_sessions WHERE account=:account AND workspace=:workspace ORDER BY id DESC")
    abstract fun history(account: String, workspace: String): Flow<List<SyncSessionEntity>>

    @Query("SELECT lastSuccess FROM sync_sessions WHERE account=:account AND workspace=:workspace ORDER BY id DESC LIMIT 1")
    protected abstract suspend fun previousSuccess(account: String, workspace: String): Long?

    @Insert
    protected abstract suspend fun insertSession(session: SyncSessionEntity)

    @Query("DELETE FROM sync_sessions WHERE account=:account AND workspace=:workspace AND id NOT IN " +
        "(SELECT id FROM sync_sessions WHERE account=:account AND workspace=:workspace ORDER BY id DESC LIMIT 100)")
    protected abstract suspend fun prune(account: String, workspace: String)

    @Transaction
    open suspend fun record(session: SyncSessionEntity) {
        insertSession(session.copy(lastSuccess = session.lastSuccess ?: previousSuccess(session.account, session.workspace)))
        prune(session.account, session.workspace)
    }

    @Query("SELECT value FROM meta WHERE key=:key")
    abstract fun observeMeta(key: String): Flow<String?>

    @Query("SELECT * FROM sync_queue WHERE account_id=:account AND workspace_id=:workspace AND state IN ('pending','rejected') ORDER BY sequence")
    abstract fun unsent(account: String, workspace: String): Flow<List<SyncQueueEntity>>

    @Query("SELECT id, title FROM cards WHERE id IN (:ids) UNION ALL " +
        "SELECT id, title FROM board_columns WHERE id IN (:ids) UNION ALL SELECT id, name AS title FROM projects WHERE id IN (:ids)")
    abstract suspend fun objectNames(ids: List<String>): List<SyncObjectName>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertIfMissing(packet: SyncQueueEntity): Long

    @Query("SELECT * FROM sync_queue WHERE operation_id = :operationId")
    abstract suspend fun findByOperationId(operationId: String): SyncQueueEntity?

    /** Повтор не меняет ни состояние, ни содержимое ранее записанного пакета. */
    @Transaction
    open suspend fun enqueue(packet: SyncQueueEntity): EnqueueResult {
        require(packet.sequence == 0L && packet.state == "pending" && packet.failureCode == null)
        require(packet.operationId.isNotBlank() && packet.accountId.isNotBlank() && packet.workspaceId.isNotBlank())
        require(packet.workspaceId != "unresolved")
        require(packet.protocolVersion > 0 && packet.payload.isNotBlank())
        if (insertIfMissing(packet) != -1L) return EnqueueResult.INSERTED
        val existing = checkNotNull(findByOperationId(packet.operationId))
        return if (existing.copy(sequence = 0, state = "pending", failureCode = null) == packet) EnqueueResult.ALREADY_PRESENT
        else EnqueueResult.CONFLICT
    }

    /**
     * Действие может выполнять только изменения той же Room-базы. При отказе оно должно
     * выбросить исключение, чтобы пакет и изменения откатились. Сетевой ввод-вывод здесь недопопустим.
     * Повтор или конфликт UUID не запускает действие повторно.
     */
    @Transaction
    open suspend fun applyAndEnqueue(packet: SyncQueueEntity, action: suspend () -> Unit): EnqueueResult {
        val result = enqueue(packet)
        if (result == EnqueueResult.INSERTED) action()
        return result
    }

    @Query("SELECT * FROM sync_queue WHERE account_id = :accountId AND workspace_id = :workspaceId AND workspace_id != 'unresolved' ORDER BY sequence")
    abstract suspend fun forWorkspace(accountId: String, workspaceId: String): List<SyncQueueEntity>
    @Query("SELECT COALESCE(MAX(sequence), 0) FROM sync_queue WHERE account_id=:account AND workspace_id=:workspace")
    abstract suspend fun boundary(account: String, workspace: String): Long

    @Query("SELECT * FROM sync_queue WHERE account_id=:account AND workspace_id=:workspace AND state IN ('pending','rejected') AND sequence > :after AND sequence <= :end ORDER BY sequence LIMIT 32")
    abstract suspend fun outstanding(account: String, workspace: String, after: Long, end: Long): List<SyncQueueEntity>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE account_id=:account AND workspace_id=:workspace AND state=:state")
    abstract suspend fun countState(account: String, workspace: String, state: String): Int

    @Query(
        "SELECT operation_id AS operationId, failure_code AS code FROM sync_queue " +
            "WHERE account_id=:account AND workspace_id=:workspace AND state='rejected' ORDER BY sequence LIMIT 50",
    )
    abstract suspend fun firstFailures(account: String, workspace: String): List<QueueFailure>

    /** Изменяет только ожидающий пакет указанного профиля; повторный ответ не меняет другие состояния. */
    @Query("UPDATE sync_queue SET state = 'accepted', failure_code = NULL WHERE operation_id = :operationId AND account_id = :accountId AND workspace_id = :workspaceId AND workspace_id != 'unresolved' AND state = 'pending'")
    abstract suspend fun markAccepted(accountId: String, workspaceId: String, operationId: String): Int

    @Query("UPDATE sync_queue SET state = 'rejected', failure_code = :failureCode WHERE operation_id = :operationId AND account_id = :accountId AND workspace_id = :workspaceId AND workspace_id != 'unresolved' AND state = 'pending'")
    protected abstract suspend fun rejectPending(accountId: String, workspaceId: String, operationId: String, failureCode: String): Int

    /** Сохраняем только ограниченный код ошибки, без текста ответа сервера и персональных данных. */
    open suspend fun markRejected(accountId: String, workspaceId: String, operationId: String, failureCode: String): Int {
        require(failureCode.length in 1..64 && failureCode.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' })
        return rejectPending(accountId, workspaceId, operationId, failureCode)
    }

    /** Повтор по явному действию сохраняет UUID и исходное содержимое. */
    @Query("UPDATE sync_queue SET state = 'pending', failure_code = NULL WHERE operation_id = :operationId AND account_id = :accountId AND workspace_id = :workspaceId AND workspace_id != 'unresolved' AND state = 'rejected' AND failure_code IS NOT 'unsupported_inbox_return' AND failure_code IS NOT 'card_deleted' AND failure_code IS NOT 'week_closed'")
    abstract suspend fun retryRejected(accountId: String, workspaceId: String, operationId: String): Int
}

/** Конфликт UUID не раскрывает данные другого профиля. */
enum class EnqueueResult { INSERTED, ALREADY_PRESENT, CONFLICT }

data class QueueFailure(val operationId: String, val code: String?)

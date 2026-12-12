package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Transaction
import androidx.room3.Query
import app.assister.core.database.entity.SyncQueueEntity

/** Хранилище пакетов. Транспорт и преобразование старой истории сюда не подключены. */
@Dao
abstract class SyncQueueDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertIfMissing(packet: SyncQueueEntity): Long

    @Query("SELECT * FROM sync_queue WHERE operation_id = :operationId")
    protected abstract suspend fun findByOperationId(operationId: String): SyncQueueEntity?

    /** Повтор не меняет ни состояние, ни содержимое ранее записанного пакета. */
    @Transaction
    open suspend fun enqueue(packet: SyncQueueEntity): EnqueueResult {
        require(packet.sequence == 0L && packet.state == "pending" && packet.failureCode == null)
        require(packet.operationId.isNotBlank() && packet.accountId.isNotBlank() && packet.workspaceId.isNotBlank())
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

    @Query("SELECT * FROM sync_queue WHERE account_id = :accountId AND workspace_id = :workspaceId ORDER BY sequence")
    abstract suspend fun forWorkspace(accountId: String, workspaceId: String): List<SyncQueueEntity>
    /** Изменяет только ожидающий пакет указанного профиля; повторный ответ не меняет другие состояния. */
    @Query("UPDATE sync_queue SET state = 'accepted', failure_code = NULL WHERE operation_id = :operationId AND account_id = :accountId AND workspace_id = :workspaceId AND state = 'pending'")
    abstract suspend fun markAccepted(accountId: String, workspaceId: String, operationId: String): Int

    @Query("UPDATE sync_queue SET state = 'rejected', failure_code = :failureCode WHERE operation_id = :operationId AND account_id = :accountId AND workspace_id = :workspaceId AND state = 'pending'")
    protected abstract suspend fun rejectPending(accountId: String, workspaceId: String, operationId: String, failureCode: String): Int

    /** Сохраняем только ограниченный код ошибки, без текста ответа сервера и персональных данных. */
    open suspend fun markRejected(accountId: String, workspaceId: String, operationId: String, failureCode: String): Int {
        require(failureCode.length in 1..64 && failureCode.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' })
        return rejectPending(accountId, workspaceId, operationId, failureCode)
    }

    /** Повтор по явному действию сохраняет UUID и исходное содержимое. */
    @Query("UPDATE sync_queue SET state = 'pending', failure_code = NULL WHERE operation_id = :operationId AND account_id = :accountId AND workspace_id = :workspaceId AND state = 'rejected'")
    abstract suspend fun retryRejected(accountId: String, workspaceId: String, operationId: String): Int
}

/** Конфликт UUID не раскрывает данные другого профиля. */
enum class EnqueueResult { INSERTED, ALREADY_PRESENT, CONFLICT }

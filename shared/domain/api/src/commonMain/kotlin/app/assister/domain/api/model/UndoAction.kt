package app.assister.domain.api.model

/**
 * Доступная для отмены локальная команда; идентификатор сохраняется после перезапуска.
 * Название, проект и колонка — текущие значения карточки для уведомления, [done] — статус, установленный командой [UndoKind.Status].
 */
data class UndoAction(
    val id: Long,
    val cardId: CardId,
    val kind: UndoKind,
    val cardTitle: String = "",
    val projectName: String = "",
    val columnName: String = "",
    val done: Boolean? = null,
)

/** Успешная запись карточки. ID есть только у транзакции, которая создала действие с отменой. */
data class CardChange(val undoId: Long? = null)

enum class UndoKind { Move, Status, Delete, Create, VoiceCreate }

sealed interface UndoResult {
    data object Applied : UndoResult
    data object AlreadyUndone : UndoResult
    data class Conflict(val reason: String) : UndoResult
    data class Unavailable(val reason: String) : UndoResult
}

package app.assister.domain.api.model

enum class ImportAction { Preview, Confirm, Cancel, DiscardRejected }

sealed interface ImportResult {
    data class Preview(val names: List<String>, val cards: Int, val weeks: Int) : ImportResult
    data object Empty : ImportResult
    data object Queued : ImportResult
    data object Cancelled : ImportResult
}

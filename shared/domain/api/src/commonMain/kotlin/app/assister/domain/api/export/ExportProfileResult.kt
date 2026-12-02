package app.assister.domain.api.export

sealed interface ExportProfileResult {
    data class Success(val path: String) : ExportProfileResult
    data class Failure(val message: String?) : ExportProfileResult
}

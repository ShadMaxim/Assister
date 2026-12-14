package app.assister.domain.api.usecase


fun interface RetrySyncOperationUseCase {
    operator suspend fun invoke(operationId: String): Unit
}

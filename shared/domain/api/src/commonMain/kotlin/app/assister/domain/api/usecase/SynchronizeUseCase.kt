package app.assister.domain.api.usecase


fun interface SynchronizeUseCase {
    operator suspend fun invoke(): Unit
}

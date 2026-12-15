package app.assister.domain.api.usecase

fun interface SetAutomaticSyncUseCase {
    suspend operator fun invoke(enabled: Boolean)
}

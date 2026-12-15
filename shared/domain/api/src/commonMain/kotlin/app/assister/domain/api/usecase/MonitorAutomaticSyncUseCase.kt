package app.assister.domain.api.usecase

fun interface MonitorAutomaticSyncUseCase {
    suspend operator fun invoke()
}

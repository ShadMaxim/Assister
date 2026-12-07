package app.assister.domain.api.usecase

fun interface SetWeeklyTargetUseCase {
    suspend operator fun invoke(value: Int?)
}

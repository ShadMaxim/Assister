package app.assister.domain.api.usecase

import kotlinx.coroutines.flow.Flow

fun interface ObserveWeeklyTargetUseCase {
    operator fun invoke(): Flow<Int?>
}

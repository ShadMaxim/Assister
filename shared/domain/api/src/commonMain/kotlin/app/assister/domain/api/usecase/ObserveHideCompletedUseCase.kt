package app.assister.domain.api.usecase

import kotlinx.coroutines.flow.Flow

interface ObserveHideCompletedUseCase { operator fun invoke(): Flow<Boolean> }

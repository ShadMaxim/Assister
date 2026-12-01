package app.assister.domain.api.usecase

import kotlinx.coroutines.flow.Flow

interface SetHideCompletedUseCase { suspend operator fun invoke(value: Boolean) }

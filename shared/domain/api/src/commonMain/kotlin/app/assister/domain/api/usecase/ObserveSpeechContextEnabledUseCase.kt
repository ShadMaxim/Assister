package app.assister.domain.api.usecase

import kotlinx.coroutines.flow.Flow

fun interface ObserveSpeechContextEnabledUseCase { operator fun invoke(): Flow<Boolean> }

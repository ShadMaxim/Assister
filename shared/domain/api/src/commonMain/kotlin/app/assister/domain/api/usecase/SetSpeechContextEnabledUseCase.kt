package app.assister.domain.api.usecase

fun interface SetSpeechContextEnabledUseCase { suspend operator fun invoke(enabled: Boolean) }

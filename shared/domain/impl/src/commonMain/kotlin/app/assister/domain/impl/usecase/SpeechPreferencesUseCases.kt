package app.assister.domain.impl.usecase

import app.assister.domain.api.repository.SpeechPreferencesRepository
import app.assister.domain.api.usecase.ObserveSpeechContextEnabledUseCase
import app.assister.domain.api.usecase.SetSpeechContextEnabledUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultObserveSpeechContextEnabledUseCase(private val repository: SpeechPreferencesRepository) : ObserveSpeechContextEnabledUseCase {
    override fun invoke() = repository.observeContextEnabled()
}

@ContributesBinding(AppScope::class)
class DefaultSetSpeechContextEnabledUseCase(private val repository: SpeechPreferencesRepository) : SetSpeechContextEnabledUseCase {
    override suspend fun invoke(enabled: Boolean) = repository.setContextEnabled(enabled)
}

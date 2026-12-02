package app.assister.root.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.speech.SpeechPermission
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.root.api.SettingsComponent
import app.assister.root.api.SettingsState
import app.assister.root.api.DesktopSettingsRuntime
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.*
import kotlinx.datetime.toLocalDateTime

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultSettingsComponentFactory : SettingsComponent.Factory {
    override fun invoke(context: ComponentContext): DefaultSettingsComponent
}

@AssistedInject
class DefaultSettingsComponent internal constructor(factory: SettingsStoreFactory, dispatchers: AppDispatchers, private val clock: kotlin.time.Clock, @Assisted context: ComponentContext) : SettingsComponent, ComponentContext by context {
    private val zones = kotlinx.datetime.TimeZone.availableZoneIds.sorted()
    private val store = instanceKeeper.getStore { factory.create() }
    override val uiState = store.mapStateIn(componentScope(dispatchers)) { state ->
        val zone = state.zone
        val effective = zone?.zoneAt(clock.now())
        val pending = zone?.pending?.takeIf { zone.pendingFrom?.let { from -> clock.now() < from } == true }
        val caps = state.speechCapabilities
        val (speechStatus, speechDetail) = speechStatus(caps, state.speechChecking)
        SettingsState(backgroundMode = DesktopSettingsRuntime.backgroundMode, launchAtLogin = DesktopSettingsRuntime.launchAtLogin,
            launchStatus = DesktopSettingsRuntime.launchStatus, hotKeyStatus = DesktopSettingsRuntime.hotKeyStatus,
            speechStatus = speechStatus, speechDetail = speechDetail, speechContextEnabled = state.speechContext,
            speechError = state.speechPreferenceError ?: state.speechError, zone = effective?.id.orEmpty(), pending = pending?.id,
            boundary = if (zone != null && state.week != null) state.week.period.closesAt.toLocalDateTime(effective ?: zone.current).toString().replace('T', ' ') else "",
            appliesFrom = if (pending != null) zone.pendingFrom?.toLocalDateTime(zone.current)?.date?.toString() else null,
            zones = zones, hideCompleted = state.filter ?: false, loading = zone == null || state.week == null || state.filter == null,
            busy = state.busy, error = state.error)
            .copy(exportBusy = state.exportBusy, exportPath = state.exportPath, exportError = state.exportError)
    }
    override fun setZone(value: String) = store.accept(SettingsStore.Intent.Zone(value))
    override fun setHideCompleted(value: Boolean) = store.accept(SettingsStore.Intent.Filter(value))
    override fun setSpeechContextEnabled(value: Boolean) = store.accept(SettingsStore.Intent.SpeechContext(value))
    override fun setBackgroundMode(value: Boolean) { DesktopSettingsRuntime.onBackgroundModeChanged(value) }
    override fun setLaunchAtLogin(value: Boolean) { DesktopSettingsRuntime.onLaunchAtLoginChanged(value) }
    override fun exportProfile() = store.accept(SettingsStore.Intent.Export)
    override fun retry() = store.accept(SettingsStore.Intent.Retry)
}

internal fun speechStatus(caps: app.assister.core.speech.SpeechCapabilities?, checking: Boolean): Pair<String, String> {
    val speechStatus = when {
            checking -> "Проверяем доступность…"
            caps == null || !caps.localeSupported || !caps.available -> "ru-RU · недоступно"
            caps.microphonePermission == SpeechPermission.Denied || caps.microphonePermission == SpeechPermission.Restricted || caps.speechPermission == SpeechPermission.Denied || caps.speechPermission == SpeechPermission.Restricted -> "ru-RU · нет разрешения"
            caps.onDeviceSupported -> "ru-RU · на устройстве"
            else -> "ru-RU · может использовать сеть Apple"
        }
    val speechDetail = when {
            caps == null -> ""
            !caps.localeSupported || !caps.available -> "Распознавание сейчас недоступно. Можно вводить команды текстом."
            caps.microphonePermission == SpeechPermission.Denied || caps.microphonePermission == SpeechPermission.Restricted -> "Нет доступа к микрофону. Измените разрешение в системных настройках."
            caps.speechPermission == SpeechPermission.Denied || caps.speechPermission == SpeechPermission.Restricted -> "Нет доступа к распознаванию речи. Измените разрешение в системных настройках."
            caps.microphonePermission == SpeechPermission.Undetermined || caps.speechPermission == SpeechPermission.Undetermined -> "Разрешения будут запрошены при начале записи."
            else -> "Аудио не сохраняется и не отправляется на сервер Assister."
        }
    return speechStatus to speechDetail
}

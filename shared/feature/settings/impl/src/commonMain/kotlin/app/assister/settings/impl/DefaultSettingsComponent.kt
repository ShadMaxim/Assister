package app.assister.settings.impl

import app.assister.core.auth.RecoveryAction
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.speech.SpeechPermission
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsState
import app.assister.core.system.BackgroundModeState
import app.assister.core.system.GlobalHotKeyState
import app.assister.core.system.LoginItemStatus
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
        val system = state.system
        SettingsState(
            backgroundMode = system?.backgroundMode?.enabled ?: true,
            backgroundModeDetail = backgroundModeDetail(system?.backgroundMode),
            hotKeyEnabled = system?.hotKeyEnabled ?: true,
            launchAtLogin = system?.launchAtLogin?.enabled ?: false,
            launchStatus = system?.launchAtLogin?.status?.settingsLabel() ?: CHECKING,
            hotKeyStatus = system?.hotKey?.settingsLabel() ?: CHECKING,
            speechStatus = speechStatus,
            speechDetail = speechDetail,
            speechContextEnabled = state.speechContext,
            speechError = state.speechPreferenceError ?: state.speechError,
            zone = effective?.id.orEmpty(),
            pending = pending?.id,
            boundary = if (zone != null && state.week != null) state.week.period.closesAt.toLocalDateTime(effective ?: zone.current).toString().replace('T', ' ') else "",
            appliesFrom = if (pending != null) zone.pendingFrom?.toLocalDateTime(zone.current)?.date?.toString() else null,
            zones = zones,
            hideCompleted = state.filter ?: false,
            loading = zone == null || state.week == null || state.filter == null,
            weeklyTarget = state.weeklyTarget,
            busy = state.busy,
            error = state.error,
        )
            .let { settings ->
                val sync = state.activeSync
                settings.copy(workspaceReady = sync?.workspaceReady, revision = sync?.revision)
            }
            .copy(exportBusy = state.exportBusy, exportPath = state.exportPath, exportError = state.exportError, google = state.google, emailCode = state.emailCode, recovery = state.recovery, confirmationEmail = state.confirmationEmail, accountEmail = state.accountEmail, accountBusy = state.accountBusy, accountError = state.accountError, logout = state.logout, deletion = state.deletion, accountDeleted = state.accountDeleted)
    }
    override fun setZone(value: String) = store.accept(SettingsStore.Intent.Zone(value))
    override fun setHideCompleted(value: Boolean) = store.accept(SettingsStore.Intent.Filter(value))
    override fun setWeeklyTarget(value: Int?) = store.accept(SettingsStore.Intent.WeeklyTarget(value))
    override fun setSpeechContextEnabled(value: Boolean) = store.accept(SettingsStore.Intent.SpeechContext(value))
    override fun setHotKeyEnabled(value: Boolean) = store.accept(SettingsStore.Intent.HotKeyEnabled(value))
    override fun setBackgroundMode(value: Boolean) = store.accept(SettingsStore.Intent.BackgroundMode(value))
    override fun setLaunchAtLogin(value: Boolean) = store.accept(SettingsStore.Intent.LaunchAtLogin(value))
    override fun exportProfile() = store.accept(SettingsStore.Intent.Export)
    override fun googleLogin(cancel: Boolean) = store.accept(SettingsStore.Intent.Google(cancel))
    override fun verifyEmailCode(email: String, code: String) = store.accept(SettingsStore.Intent.VerifyCode(email, code))
    override fun requestEmailCode(email: String) = store.accept(SettingsStore.Intent.RequestCode(email))
    override fun recover(action: RecoveryAction) = store.accept(SettingsStore.Intent.Recover(action))
    override fun register(email: String, password: String) = store.accept(SettingsStore.Intent.Register(email, password))
    override fun signIn(email: String, password: String) = store.accept(SettingsStore.Intent.SignIn(email, password))
    override fun signOut() = store.accept(SettingsStore.Intent.SignOut)
    override fun startDeletion() = store.accept(SettingsStore.Intent.StartDeletion)
    override fun confirmDeletion() = store.accept(SettingsStore.Intent.ConfirmDeletion)
    override fun cancelDeletion() = store.accept(SettingsStore.Intent.CancelDeletion)
    override fun deleteAccount(password: String) = store.accept(SettingsStore.Intent.Delete(password))
    override fun signOutEverywhere() = store.accept(SettingsStore.Intent.SignOutEverywhere)
    override fun cancelLogout() = store.accept(SettingsStore.Intent.CancelLogout)
    override fun waitForSync() = store.accept(SettingsStore.Intent.WaitForSync)
    override fun discardAndSignOut(ids: Set<String>) = store.accept(SettingsStore.Intent.Discard(ids))
    override fun retry() = store.accept(SettingsStore.Intent.Retry)
}

internal fun speechStatus(caps: app.assister.core.speech.SpeechCapabilities?, checking: Boolean): Pair<String, String> {
    val speechStatus = when {
            checking -> "Проверяем доступность…"
            caps == null || !caps.canBegin -> "ru-RU · недоступно"
            caps.microphonePermission == SpeechPermission.Denied || caps.microphonePermission == SpeechPermission.Restricted || caps.speechPermission == SpeechPermission.Denied || caps.speechPermission == SpeechPermission.Restricted -> "ru-RU · нет разрешения"
            caps.microphonePermission == SpeechPermission.Undetermined -> "ru-RU · нужен доступ к микрофону"
            caps.onDeviceSupported -> "ru-RU · на устройстве"
            else -> "ru-RU · может использовать сеть Apple"
        }
    val speechDetail = when {
            caps == null -> ""
            !caps.canBegin -> "Распознавание сейчас недоступно. Можно вводить команды текстом."
            caps.microphonePermission == SpeechPermission.Denied || caps.microphonePermission == SpeechPermission.Restricted -> "Нет доступа к микрофону. Измените разрешение в системных настройках."
            caps.speechPermission == SpeechPermission.Denied || caps.speechPermission == SpeechPermission.Restricted -> "Нет доступа к распознаванию речи. Измените разрешение в системных настройках."
            caps.microphonePermission == SpeechPermission.Undetermined || caps.speechPermission == SpeechPermission.Undetermined -> "Разрешения будут запрошены при начале записи."
            else -> "Аудио не сохраняется и не отправляется на сервер Ritm."
        }
    return speechStatus to speechDetail
}

private const val CHECKING = "Проверяем…"

internal fun backgroundModeDetail(state: BackgroundModeState?): String =
    if (state?.iconAvailable == false) "Системный трей недоступен: закрытие окна завершает Ritm."
    else "Фоновый режим скрывает окно и оставляет значок Ritm."

internal fun LoginItemStatus.settingsLabel(): String = when (this) {
    LoginItemStatus.Checking -> CHECKING
    LoginItemStatus.Enabled -> "включён"
    LoginItemStatus.Disabled -> "выключен"
    LoginItemStatus.RequiresApproval -> "требует подтверждения системы"
    LoginItemStatus.Unavailable -> "недоступен в этом пакете"
    LoginItemStatus.Unsupported -> "недоступен на этой платформе"
    is LoginItemStatus.Failed -> "ошибка: $message"
}

internal fun GlobalHotKeyState.settingsLabel(): String = when (this) {
    GlobalHotKeyState.Starting -> "проверяется"
    GlobalHotKeyState.Registered -> "зарегистрировано"
    GlobalHotKeyState.Conflict -> "занято другим приложением"
    is GlobalHotKeyState.Failed -> "ошибка: $message"
    GlobalHotKeyState.Disabled -> "выключено"
    GlobalHotKeyState.Stopped -> "не зарегистрировано"
    GlobalHotKeyState.Unsupported -> "недоступно на этой платформе"
}

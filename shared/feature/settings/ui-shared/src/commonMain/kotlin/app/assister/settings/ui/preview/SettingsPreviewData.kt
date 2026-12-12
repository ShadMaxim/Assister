package app.assister.settings.ui.preview

import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsState
import kotlinx.coroutines.flow.MutableStateFlow

val previewSettings = SettingsState(
    zone = "Europe/Minsk",
    boundary = "пн 07.12.2026 00:00",
    zones = listOf("Europe/Minsk", "Europe/Moscow", "Europe/Warsaw"),
    speechStatus = "ru-RU · доступно",
    speechDetail = "Распознавание работает на устройстве.",
    speechContextEnabled = true,
    loading = false,
    launchStatus = "Включено",
    hotKeyStatus = "⌥Space · работает",
)

val previewSettingsLoading = SettingsState()

val previewSettingsPendingZone = previewSettings.copy(pending = "Europe/Moscow", appliesFrom = "пн 07.12.2026 00:00")

val previewSettingsBusy = previewSettings.copy(busy = true, exportBusy = true)

val previewSettingsSpeechUnavailable = previewSettings.copy(
    speechStatus = "ru-RU · недоступно",
    speechDetail = "Можно вводить команды текстом.",
    speechContextEnabled = null,
    speechError = "Не удалось сохранить настройку распознавания.",
)

val previewSettingsExported = previewSettings.copy(exportPath = "~/Documents/assister-profile.json")

val previewSettingsErrors = previewSettings.copy(
    error = "Не удалось сохранить настройки. Попробуйте ещё раз.",
    exportError = "Не удалось выгрузить профиль.",
    backgroundMode = false,
    launchAtLogin = false,
    launchStatus = "Требуется разрешение",
    hotKeyStatus = "Сочетание занято другим приложением",
)

fun previewSettingsComponent(state: SettingsState) = object : SettingsComponent {
    override val uiState = MutableStateFlow(state)
    override fun setZone(value: String) = Unit
    override fun setHideCompleted(value: Boolean) = Unit
    override fun setWeeklyTarget(value: Int?) = Unit
    override fun setSpeechContextEnabled(value: Boolean) = Unit
    override fun setHotKeyEnabled(value: Boolean) = Unit
    override fun setBackgroundMode(value: Boolean) = Unit
    override fun setLaunchAtLogin(value: Boolean) = Unit
    override fun retry() = Unit
}

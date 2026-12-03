package app.assister.core.system

import kotlinx.coroutines.flow.StateFlow

/** Запуск Assister при входе в систему. */
interface LaunchAtLogin {
    val state: StateFlow<LaunchAtLoginState>

    /** Перечитывает состояние у системы. */
    suspend fun refresh()

    /** Включает или выключает запуск; выбор сохраняется, только если система его приняла. */
    suspend fun setEnabled(enabled: Boolean)
}

/** [enabled] — сохранённый выбор пользователя, [status] — ответ системы. */
data class LaunchAtLoginState(val enabled: Boolean, val status: LoginItemStatus)

sealed interface LoginItemStatus {
    data object Checking : LoginItemStatus
    data object Enabled : LoginItemStatus
    data object Disabled : LoginItemStatus
    data object RequiresApproval : LoginItemStatus

    /** Приложение запущено не из установленного пакета, например из Gradle или IDE. */
    data object Unavailable : LoginItemStatus

    /** Платформа не поддерживает запуск при входе. */
    data object Unsupported : LoginItemStatus
    data class Failed(val message: String) : LoginItemStatus
}

package app.assister.root.api

import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

data class SettingsState(
    val zone: String = "", val pending: String? = null, val boundary: String = "",
    val appliesFrom: String? = null, val hideCompleted: Boolean = false,
    val zones: List<String> = emptyList(),
    val speechStatus: String = "Проверяем доступность…", val speechDetail: String = "",
    val speechContextEnabled: Boolean? = null, val speechError: String? = null,
    val loading: Boolean = true, val busy: Boolean = false, val error: String? = null,
)

interface SettingsComponent {
    val uiState: StateFlow<SettingsState>
    fun setZone(value: String)
    fun setHideCompleted(value: Boolean)
    fun setSpeechContextEnabled(value: Boolean)
    fun retry()
    fun interface Factory { operator fun invoke(context: ComponentContext): SettingsComponent }
}

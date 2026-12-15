package app.assister.settings.ui.mobile

import app.assister.core.auth.RecoveryAction
import app.assister.settings.ui.account.DeleteAccountRow
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.SettingsState
import app.assister.settings.ui.account.AccountSettings
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.settings.ui.preview.previewSettingsLoading
import app.assister.settings.ui.preview.previewSettings
import app.assister.settings.ui.preview.previewSettingsPendingZone
import app.assister.settings.ui.preview.previewSettingsBusy
import app.assister.settings.ui.preview.previewSettingsSpeechUnavailable
import app.assister.settings.ui.preview.previewSettingsExported
import app.assister.settings.ui.preview.previewSettingsErrors

@Composable
internal fun SettingsScreen(state: SettingsState, onZone: (String) -> Unit, onFilter: (Boolean) -> Unit, onSpeechContext: (Boolean) -> Unit, onExport: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier, onSignIn: (String, String) -> Unit = { _, _ -> }, onSignOut: () -> Unit = {}, onGlobalExit: () -> Unit = {}, onDelete: () -> Unit = {}, onRegister: (String, String) -> Unit = { _, _ -> }, onRecover: (RecoveryAction) -> Unit = {}, onRequestCode: (String) -> Unit = {}) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var zonesOpen by remember { mutableStateOf(false) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val syncSection = app.assister.settings.api.LocalSyncSection.current.takeIf { state.accountEmail != null }
    LazyColumn(modifier.fillMaxSize().background(colors.bgBase).padding(horizontal = AssisterSpacing.xl), state = list, verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s), contentPadding = PaddingValues(vertical = AssisterSpacing.l)) {
        item { Text("Настройки", style = type.screenTitle, color = colors.textPrimary) }
        item { AccountSettings(state, onSignIn, onSignOut, onRegister = onRegister, onRecover = onRecover, onRequestCode = onRequestCode, manualSync = syncSection != null, onGlobalExit = onGlobalExit, onData = {
            scope.launch {
                val extra = if (zonesOpen) state.zones.take(100).size else 0
                // Перед данными идут заголовок, аккаунт, четыре строки времени и три строки голоса.
                val dataIndex = 2 + 4 + 3 + extra + if (syncSection != null) 1 else 0
                list.animateScrollToItem(dataIndex)
            }
        }) }
        if (syncSection != null) item(key = "sync") { syncSection() }
        item { SettingsGroupTitle("ВРЕМЯ") }
        item { SettingRow("Часовой пояс", state.pending?.let { "$it · запланирован" } ?: state.zone, enabled = !state.busy) { zonesOpen = !zonesOpen } }
        if (zonesOpen) items(state.zones.take(100), key = { it }) { zone -> Text(zone, Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).clickable { onZone(zone); zonesOpen = false }.padding(vertical = AssisterSpacing.s), style = type.body, color = colors.textPrimary) }
        item { Text("Граница недели: ${state.boundary.ifEmpty { "загрузка…" }}", style = type.caption, color = colors.textSecondary) }
        item { ToggleRow("Скрывать выполненные", state.hideCompleted, "Они остаются в колонке до закрытия недели.", !state.busy, onFilter) }
        item { SettingsGroupTitle("ГОЛОС") }
        item { Text(state.speechStatus, style = type.bodyStrong, color = colors.textPrimary); Text(state.speechDetail, style = type.caption, color = colors.textSecondary) }
        item { ToggleRow("Подсказывать названия", state.speechContextEnabled == true, "Названия проектов и карточек используются только как контекст распознавания.", state.speechContextEnabled != null, onSpeechContext) }
        item { SettingsGroupTitle("ДАННЫЕ") }
        item { Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(AssisterSpacing.m)) { Text("Выгрузить профиль", style = type.bodyStrong, color = colors.textPrimary); Text("Сохранить проекты, карточки и историю в JSON-файл.", style = type.caption, color = colors.textSecondary); Text(if (state.exportBusy) "Выгружаем…" else "Выбрать место", Modifier.padding(top = AssisterSpacing.s).clickable(enabled = !state.exportBusy, role = Role.Button, onClick = onExport).semantics { contentDescription = "Выгрузить профиль" }, style = type.bodyStrong, color = if (state.exportBusy) colors.textMuted else colors.accent); state.exportPath?.let { Text("Сохранено: $it", style = type.caption, color = colors.textSecondary) }; state.exportError?.let { Text(it, style = type.caption, color = colors.danger) } } }
        item { DeleteAccountRow(state, onDelete) }
        state.error?.let { error -> item { Text(error, style = type.caption, color = colors.danger); Text("Обновить", Modifier.clickable(onClick = onRetry), style = type.bodyStrong, color = colors.accent) } }
    }
}

@Composable
private fun SettingsScreenPreview(state: SettingsState) {
    AssisterMobilePreview { SettingsScreen(state, {}, {}, {}, {}, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Загрузка", widthDp = 412, heightDp = 915)
private fun SettingsScreen_LoadingPreview() = SettingsScreenPreview(previewSettingsLoading)

@Composable
@Preview(name = "Настройки", widthDp = 412, heightDp = 915)
private fun SettingsScreen_ContentPreview() = SettingsScreenPreview(previewSettings)

@Composable
@Preview(name = "Запланирована смена пояса", widthDp = 412, heightDp = 915)
private fun SettingsScreen_PendingZonePreview() = SettingsScreenPreview(previewSettingsPendingZone)

@Composable
@Preview(name = "Сохранение и выгрузка", widthDp = 412, heightDp = 915)
private fun SettingsScreen_BusyPreview() = SettingsScreenPreview(previewSettingsBusy)

@Composable
@Preview(name = "Речь недоступна", widthDp = 412, heightDp = 915)
private fun SettingsScreen_SpeechPreview() = SettingsScreenPreview(previewSettingsSpeechUnavailable)

@Composable
@Preview(name = "Профиль выгружен", widthDp = 412, heightDp = 915)
private fun SettingsScreen_ExportedPreview() = SettingsScreenPreview(previewSettingsExported)

@Composable
@Preview(name = "Ошибки", widthDp = 412, heightDp = 915)
private fun SettingsScreen_ErrorsPreview() = SettingsScreenPreview(previewSettingsErrors)

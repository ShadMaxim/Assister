package app.assister.settings.ui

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
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsState

@Composable
fun AndroidSettingsContent(component: SettingsComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    AndroidSettingsScreen(state, component::setZone, component::setHideCompleted, component::setSpeechContextEnabled, component::exportProfile, component::retry, modifier)
}

@Composable
internal fun AndroidSettingsScreen(state: SettingsState, onZone: (String) -> Unit, onFilter: (Boolean) -> Unit, onSpeechContext: (Boolean) -> Unit, onExport: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var zonesOpen by remember { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize().background(colors.bgBase).padding(horizontal = AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s), contentPadding = PaddingValues(vertical = AssisterSpacing.l)) {
        item { Text("Настройки", style = type.screenTitle, color = colors.textPrimary) }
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
        state.error?.let { error -> item { Text(error, style = type.caption, color = colors.danger); Text("Обновить", Modifier.clickable(onClick = onRetry), style = type.bodyStrong, color = colors.accent) } }
    }
}

@Composable private fun SettingsGroupTitle(text: String) { Text(text, style = AssisterTheme.typography.label, color = AssisterTheme.colors.textMuted, modifier = Modifier.padding(top = AssisterSpacing.s)) }
@Composable private fun SettingRow(title: String, value: String, enabled: Boolean, onClick: () -> Unit) { Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.listRow).clickable(enabled = enabled, role = Role.Button, onClick = onClick), horizontalArrangement = Arrangement.SpaceBetween) { Text(title, style = AssisterTheme.typography.bodyStrong, color = AssisterTheme.colors.textPrimary); Text(value, style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textSecondary) } }
@Composable private fun ToggleRow(title: String, checked: Boolean, detail: String, enabled: Boolean, onChange: (Boolean) -> Unit) { Column(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }.padding(vertical = AssisterSpacing.s)) { Text(title, style = AssisterTheme.typography.bodyStrong, color = AssisterTheme.colors.textPrimary); Text(if (checked) "Включено · $detail" else "Выключено · $detail", style = AssisterTheme.typography.caption, color = AssisterTheme.colors.textSecondary) } }

@Preview(name = "Android settings", widthDp = 412, heightDp = 915)
@Composable private fun AndroidSettingsPreview() { AssisterPreview(padding = 0.dp) { AndroidSettingsScreen(SettingsState(zone = "Europe/Minsk", boundary = "2026-12-07 00:00", speechStatus = "ru-RU · недоступно", speechDetail = "Можно вводить команды текстом.", zones = listOf("Europe/Minsk", "Europe/Moscow"), loading = false), {}, {}, {}, {}, {}, Modifier.fillMaxSize()) } }

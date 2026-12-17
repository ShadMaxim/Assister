package app.assister.settings.ui.desktop

import app.assister.settings.ui.account.DeleteAccountRow
import kotlinx.coroutines.launch
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsState
import app.assister.settings.ui.account.AccountSettings
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import androidx.compose.ui.unit.dp
import app.assister.settings.ui.preview.previewSettingsLoading
import app.assister.settings.ui.preview.previewSettings
import app.assister.settings.ui.preview.previewSettingsPendingZone
import app.assister.settings.ui.preview.previewSettingsBusy
import app.assister.settings.ui.preview.previewSettingsSpeechUnavailable
import app.assister.settings.ui.preview.previewSettingsExported
import app.assister.settings.ui.preview.previewSettingsErrors
import app.assister.settings.ui.preview.previewSettingsComponent

@Composable
fun SettingsContent(component: SettingsComponent) {
    val state by component.uiState.collectAsState()
    app.assister.settings.ui.account.DeletionWindow(state, component)
    state.logout?.let { dialog ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = component::cancelLogout,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            content = {
                LogoutPanel(
                    dialog = dialog,
                    cancel = component::cancelLogout,
                    waitForSync = component::waitForSync,
                    discard = component::discardAndSignOut,
                )
            },
        )
    }
    var query by remember(state.zone, state.pending) { mutableStateOf(state.pending ?: state.zone) }
    var weeklyTarget by remember(state.weeklyTarget) { mutableStateOf(state.weeklyTarget?.toString().orEmpty()) }
    var choosing by remember { mutableStateOf(false) }
    var voiceSelected by remember { mutableStateOf(false) }
    var appSelected by remember { mutableStateOf(false) }
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Row(Modifier.fillMaxSize().background(colors.bgBase)) {
        Column(Modifier.width(AssisterSizes.Desktop.sidebar).fillMaxHeight().border(AssisterSizes.Stroke.hairline, colors.borderDefault).padding(AssisterSpacing.l)) {
            Text("Настройки", style = type.bodyStrong, color = colors.textPrimary)
            Spacer(Modifier.height(AssisterSpacing.l))
            Text("Неделя и время", Modifier.fillMaxWidth().background(if (!voiceSelected && !appSelected) colors.surfaceSelected else colors.bgBase, AssisterTheme.shapes.item).clickable { voiceSelected = false; appSelected = false }.padding(AssisterSpacing.s), color = colors.textPrimary, style = type.body)
            Text("Голос", Modifier.fillMaxWidth().background(if (voiceSelected) colors.surfaceSelected else colors.bgBase, AssisterTheme.shapes.item).clickable { voiceSelected = true; appSelected = false }.padding(AssisterSpacing.s), color = colors.textPrimary, style = type.body)
            Text("Приложение", Modifier.fillMaxWidth().background(if (appSelected) colors.surfaceSelected else colors.bgBase, AssisterTheme.shapes.item).clickable { appSelected = true; voiceSelected = false }.padding(AssisterSpacing.s), color = colors.textPrimary, style = type.body)
        }
        val dataSection = remember { BringIntoViewRequester() }
        val scope = rememberCoroutineScope()
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(AssisterSpacing.xxl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.toast)) {
            AccountSettings(state, component::signIn, component::signOut, onRegister = component::register, onRecover = component::recover, onRequestCode = component::requestEmailCode, onGoogle = component::googleLogin, onVerifyCode = component::verifyEmailCode, manualSync = true, onGlobalExit = component::signOutEverywhere, onData = { scope.launch { dataSection.bringIntoView() } })
            app.assister.settings.api.LocalSyncSection.current?.invoke()
            if (appSelected) {
                Text("ПРИЛОЖЕНИЕ", style = type.label, color = colors.textMuted)
                Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.popover).border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.popover)) {
                    AppToggleRow("Работать в строке меню после закрытия окна", state.backgroundMode, state.backgroundModeDetail, component::setBackgroundMode, colors, type)
                    Spacer(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.hairline).background(colors.borderDefault))
                    AppToggleRow("Запускать при входе в систему", state.launchAtLogin, state.launchStatus, component::setLaunchAtLogin, colors, type)
                    Spacer(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.hairline).background(colors.borderDefault))
                    AppToggleRow(
                        title = "Быстро добавить поверх приложений",
                        checked = state.hotKeyEnabled,
                        detail = "${AssisterTheme.shortcuts.quickAdd} · ${state.hotKeyStatus}",
                        onChange = component::setHotKeyEnabled,
                        colors = colors,
                        type = type,
                    )
                }
            } else if (voiceSelected) {
                Text("ГОЛОС", style = type.label, color = colors.textMuted)
                Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.popover).border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.popover)) {
                    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                            Text("Распознавание · Apple Speech", style = type.bodyStrong, color = colors.textPrimary)
                            Text(state.speechDetail, style = type.caption, color = colors.textMuted)
                        }
                        Text(state.speechStatus, style = type.meta, color = colors.textSecondary)
                    }
                    Spacer(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.hairline).background(colors.borderDefault))
                    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                            Text("Сочетание для голосовой команды", style = type.bodyStrong, color = colors.textPrimary)
                            Text("Работает в активном окне Ritm.", style = type.caption, color = colors.textMuted)
                        }
                        Text("⌥Space", style = type.meta, color = colors.textPrimary)
                    }
                    Spacer(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.hairline).background(colors.borderDefault))
                    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                            Text("Подсказывать распознавателю названия", style = type.bodyStrong, color = colors.textPrimary)
                            Text("Проекты и карточки помогают узнавать названия.", style = type.caption, color = colors.textMuted)
                        }
                        val enabled = state.speechContextEnabled == true
                        Box(Modifier.width(AssisterSizes.Desktop.projectSwitchWidth).height(AssisterSizes.Desktop.projectSwitchHeight).semantics { contentDescription = "Подсказывать распознавателю названия" }.toggleable(enabled, enabled = !state.busy && state.speechContextEnabled != null, role = Role.Switch, onValueChange = component::setSpeechContextEnabled).background(if (enabled) colors.accent else colors.controlOff, CircleShape).padding(AssisterSizes.Stroke.progress)) {
                            Box(Modifier.size(AssisterSizes.Desktop.projectSwitchThumb).align(if (enabled) Alignment.CenterEnd else Alignment.CenterStart).background(colors.textSecondary, CircleShape))
                        }
                    }
                    Spacer(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.hairline).background(colors.borderDefault))
                    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                            Text("Ориентир на неделю", color = colors.textPrimary, style = type.bodyStrong)
                            Text("Сколько открытых карточек держать в плане. Пустое значение отключает ориентир.", color = colors.textMuted, style = type.caption)
                        }
                        AssisterTextField(
                            value = weeklyTarget,
                            onValueChange = { value -> weeklyTarget = value.filter(Char::isDigit).take(4) },
                            readOnly = state.busy,
                            placeholder = "Например, 12",
                            onSubmit = {
                                val value = weeklyTarget.toIntOrNull()?.takeIf { it > 0 }
                                if (weeklyTarget.isBlank() || value != null) component.setWeeklyTarget(value)
                            },
                            modifier = Modifier.width(AssisterSizes.Desktop.sidebar),
                        )
                    }
                }
                state.speechError?.let { Text(it, color = colors.danger); Text("Обновить", Modifier.clickable { component.retry() }, color = colors.textPrimary) }
            } else {
            Text("НЕДЕЛЯ И ВРЕМЯ", style = type.label, color = colors.textMuted)
            if (state.loading) Text("Загрузка настроек…", color = colors.textMuted)
            if (!state.loading) {
                Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.popover).border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.popover)) {
                    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                            Text("Часовой пояс аккаунта", style = type.bodyStrong, color = colors.textPrimary)
                            Text("Текущий пояс: ${state.zone}. Граница недели: ${state.boundary}.", style = type.caption, color = colors.textMuted)
                            Text(state.pending?.let { "Пояс $it применяется с недели ${state.appliesFrom}." } ?: "Изменение применяется со следующей недели.", style = type.caption, color = colors.textMuted)
                        }
                        AssisterTextField(value = query, onValueChange = { query = it; choosing = true }, readOnly = state.busy, placeholder = "Часовой пояс", onSubmit = { if (query in state.zones) { choosing = false; component.setZone(query) } }, modifier = Modifier.width(AssisterSizes.Desktop.sidebar).onFocusChanged { if (it.isFocused) choosing = true })
                    }
                    if (choosing) {
                        Column(Modifier.fillMaxWidth().heightIn(max = AssisterSizes.Desktop.sidebar).verticalScroll(rememberScrollState()).background(colors.surfaceSidebar)) {
                            state.zones.filter { it.contains(query, ignoreCase = true) }.take(100).forEach { zone ->
                                Text(zone, Modifier.fillMaxWidth().clickable { query = zone; choosing = false; component.setZone(zone) }.padding(AssisterSpacing.s), color = colors.textPrimary)
                            }
                        }
                    }
                    Spacer(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.hairline).background(colors.borderDefault))
                    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                            Text("Скрывать выполненные на доске", color = colors.textPrimary, style = type.bodyStrong)
                            Text("Они остаются в колонке до закрытия недели.", color = colors.textMuted, style = type.caption)
                        }
                        Box(Modifier.width(AssisterSizes.Desktop.projectSwitchWidth).height(AssisterSizes.Desktop.projectSwitchHeight).semantics { contentDescription = "Скрывать выполненные на доске" }.toggleable(state.hideCompleted, enabled = !state.busy, role = Role.Switch, onValueChange = component::setHideCompleted).background(if (state.hideCompleted) colors.accent else colors.controlOff, CircleShape).padding(AssisterSizes.Stroke.progress)) {
                            Box(Modifier.size(AssisterSizes.Desktop.projectSwitchThumb).align(if (state.hideCompleted) Alignment.CenterEnd else Alignment.CenterStart).background(colors.textSecondary, CircleShape))
                        }
                    }
                }
            }
            }
            state.error?.let { Text(it, color = colors.textPrimary); Text("Обновить", Modifier.clickable { component.retry() }, color = colors.textPrimary) }
            Column(Modifier.fillMaxWidth().bringIntoViewRequester(dataSection), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.toast)) {
                Text("ДАННЫЕ", style = type.label, color = colors.textMuted)
                Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.popover).border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.popover)) {
                    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                            Text("Выгрузить профиль", style = type.bodyStrong, color = colors.textPrimary)
                            Text("Сохранить проекты, карточки и историю в JSON-файл.", style = type.caption, color = colors.textMuted)
                        }
                        Text(if (state.exportBusy) "Выгружаем…" else "Выгрузить", Modifier.clickable(enabled = !state.exportBusy) { component.exportProfile() }.padding(AssisterSpacing.s), color = colors.accent, style = type.bodyStrong)
                    }
                    state.exportPath?.let { path -> Text("Сохранено: $path", Modifier.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s), color = colors.textSecondary, style = type.caption) }
                    state.exportError?.let { error -> Text(error, Modifier.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s), color = colors.danger, style = type.caption) }
                }
                DeleteAccountRow(state, component::startDeletion)
            }
        }
    }
}

@Composable
private fun SettingsContentPreview(state: SettingsState) {
    AssisterPreview(padding = 0.dp) { SettingsContent(previewSettingsComponent(state)) }
}

@Composable
@Preview(name = "Загрузка", widthDp = 1100, heightDp = 760)
private fun SettingsContent_LoadingPreview() = SettingsContentPreview(previewSettingsLoading)

@Composable
@Preview(name = "Настройки", widthDp = 1100, heightDp = 760)
private fun SettingsContent_ContentPreview() = SettingsContentPreview(previewSettings)

@Composable
@Preview(name = "Запланирована смена пояса", widthDp = 1100, heightDp = 760)
private fun SettingsContent_PendingZonePreview() = SettingsContentPreview(previewSettingsPendingZone)

@Composable
@Preview(name = "Сохранение и выгрузка", widthDp = 1100, heightDp = 760)
private fun SettingsContent_BusyPreview() = SettingsContentPreview(previewSettingsBusy)

@Composable
@Preview(name = "Речь недоступна", widthDp = 1100, heightDp = 760)
private fun SettingsContent_SpeechPreview() = SettingsContentPreview(previewSettingsSpeechUnavailable)

@Composable
@Preview(name = "Профиль выгружен", widthDp = 1100, heightDp = 760)
private fun SettingsContent_ExportedPreview() = SettingsContentPreview(previewSettingsExported)

@Composable
@Preview(name = "Ошибки", widthDp = 1100, heightDp = 760)
private fun SettingsContent_ErrorsPreview() = SettingsContentPreview(previewSettingsErrors)

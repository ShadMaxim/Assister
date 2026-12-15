package app.assister.sync.ui.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.core.ui.theme.*
import app.assister.sync.api.*
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DesktopSyncUi : SyncUi {
    @Composable
    override fun Content(component: SyncComponent, options: SyncPlacement, modifier: Modifier) {
        val state by component.uiState.collectAsState()
        val focus = remember(component) { FocusRequester() }
        var restore by remember(component) { mutableStateOf(false) }
        LaunchedEffect(state.open) {
            if (!state.open && restore) {
                focus.requestFocus()
                restore = false
            }
        }
        fun open() {
            restore = true
            component.onIntent(SyncIntent.Open)
        }
        when (options) {
            SyncPlacement.Status -> SyncBadge(state, modifier.focusRequester(focus).clickable(role = Role.Button, onClick = ::open))
            SyncPlacement.Settings -> SettingsSection(state, component::onIntent, modifier, focus, ::open)
            SyncPlacement.Dialog -> if (state.selected != null) {
                Dialog(
                    onDismissRequest = { component.onIntent(SyncIntent.DismissConflict) },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                    content = { ConflictPanel(state, component::onIntent) },
                )
            } else if (state.open) {
                Dialog(
                    onDismissRequest = { component.onIntent(SyncIntent.Close) },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                    content = { SyncPanel(state, component::onIntent) },
                )
            }
        }
    }
}

@Composable
internal fun SyncBadge(state: SyncUiState, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val color = when (state.tone) {
        SyncTone.Ok -> colors.accent
        SyncTone.Waiting -> colors.warning
        SyncTone.Error -> colors.danger
        SyncTone.Neutral -> colors.textMuted
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
        Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(color, CircleShape))
        Text(state.label, style = AssisterTheme.typography.meta, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SettingsSection(
    state: SyncUiState,
    send: (SyncIntent) -> Unit,
    modifier: Modifier,
    focus: FocusRequester,
    open: () -> Unit,
) {
    val colors = AssisterTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.popover)
            .padding(AssisterSpacing.l),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        content = {
            Text("СИНХРОНИЗАЦИЯ", style = AssisterTheme.typography.label, color = colors.textMuted)
            SyncBadge(state)
            Details(state)
            if (state.email != null && !state.refreshOnly && !state.busy && !state.importBusy && state.preview == null && state.selected == null) {
                Action(if (state.automatic) "Выключить автообмен" else "Включить автообмен") {
                    send(SyncIntent.SetAutomatic(!state.automatic))
                }
            }
            if (state.email != null) Meta("Последний успех · ${state.lastSuccess ?: "ещё не было"}")
            Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                Action("Подробнее", Modifier.focusRequester(focus), onClick = open)
                SendAction(state, send)
            }
            ProfileImportSection(state, send)
        },
    )
}

@Composable
private fun ImportText(text: String) {
    Text(text, style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textSecondary)
}

@Composable
internal fun ProfileImportSection(state: SyncUiState, send: (SyncIntent) -> Unit) {
    state.importNotice?.let { ImportText(it) }
    if (state.busy) return
    state.importMessage?.let { ImportText(it) }
    if (state.canDiscardImport && !state.importBusy) {
        Action("Убрать отклонённую копию из очереди") { send(SyncIntent.DiscardRejectedImport) }
    }
    if (!state.canImport) return
    val preview = state.preview
    when {
        state.importBusy -> ImportText("Подготовка копии…")
        preview == null -> Action("Добавить локальные проекты") { send(SyncIntent.PreviewImport) }
        else -> Column(
            modifier = Modifier.fillMaxWidth().background(AssisterTheme.colors.surfaceMuted, AssisterTheme.shapes.control)
                .padding(AssisterSpacing.m),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
            content = {
                Text(
                    text = "Добавить в аккаунт ${state.email}",
                    style = AssisterTheme.typography.bodyStrong,
                    color = AssisterTheme.colors.textPrimary,
                )
                if (preview.names.isNotEmpty()) ImportText(preview.names.joinToString())
                ImportText("Проектов — ${preview.names.size}, карточек — ${preview.cards}, архивных недель — ${preview.weeks}.")
                ImportText("Оригинал останется на устройстве. Копия отправится при следующей синхронизации. Если ID или недели совпадут, перенос отменится.")
                Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    Action("Подготовить копию", primary = true) { send(SyncIntent.ConfirmImport) }
                    Action("Отмена") { send(SyncIntent.CancelImport) }
                }
            },
        )
    }
}

@Composable
private fun Details(state: SyncUiState) {
    val colors = AssisterTheme.colors
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.track)
    Text(state.detail, style = AssisterTheme.typography.body, color = colors.textSecondary)
}

@Composable
internal fun SyncPanel(state: SyncUiState, send: (SyncIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val shape = AssisterTheme.shapes.dialog
    val focus = remember { FocusRequester() }
    fun close() = send(if (state.history) SyncIntent.Open else SyncIntent.Close)
    LaunchedEffect(state.history) { focus.requestFocus() }
    Column(
        modifier = Modifier.width(AssisterSizes.Desktop.syncDialogWidth).height(AssisterSizes.Desktop.syncDialogHeight)
            .background(colors.surfaceRaised, shape).border(AssisterSizes.Stroke.hairline, colors.borderDefault, shape)
            .onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { close(); true } else false
            }.padding(AssisterSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.toast),
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = if (state.history) "Журнал синхронизации" else "Синхронизация",
                    modifier = Modifier.weight(1f),
                    style = type.panelTitle,
                    color = colors.textPrimary)
                Action(if (state.history) "Назад" else "Закрыть", Modifier.focusRequester(focus)) { close() }
            }
            if (state.history) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l)) {
                    if (state.sessions.isEmpty()) item(key = "empty") { Meta("Обменов пока не было") }
                    items(state.sessions, key = { it.id }) { session ->
                        Column {
                            Meta(session.time)
                            Text(session.result, style = type.bodyStrong, color = colors.textPrimary)
                            Meta(session.counts)
                        }
                    }
                }
            } else {
                SyncBadge(state)
                Details(state)
                Text("НЕ ОТПРАВЛЕНО · ${state.changes.size}", style = type.label, color = colors.textMuted)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    if (state.changes.isEmpty()) item(key = "empty") { Meta("Очередь пуста") }
                    items(state.changes, key = { it.id }) { change ->
                        Column(Modifier.fillMaxWidth().background(colors.bgSunken, AssisterTheme.shapes.item).padding(AssisterSpacing.s)) {
                            Text(change.title, style = type.bodyStrong, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Meta("${change.action} · ${change.time}")
                            change.error?.let { Text(it, style = type.caption, color = colors.danger) }
                            if ((change.conflict != null || change.week != null) && !state.busy) {
                                Action("Открыть конфликт") { send(SyncIntent.ShowConflict(change.id)) }
                            }
                            if (change.retry && !state.busy && state.sendLabel != null) {
                                Action("Повторить правку") { send(SyncIntent.Send(change.id)) }
                            }
                        }
                    }
                }
                Column {
                    Meta("Ревизия ${state.revision ?: "—"} · последний успех ${state.lastSuccess ?: "—"}")
                    state.email?.let { Meta("Аккаунт · $it") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    Action("Журнал") { send(SyncIntent.History) }
                    Spacer(Modifier.weight(1f))
                    if (state.needsLogin) Action("Настройки") { send(SyncIntent.Settings) }
                    SendAction(state, send)
                }
            }
        },
    )
}

@Composable
private fun Meta(text: String) {
    Text(text, style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SendAction(state: SyncUiState, send: (SyncIntent) -> Unit) {
    state.sendLabel?.let { if (!state.busy) Action(it, primary = true) { send(SyncIntent.Send()) } }
}

@Composable
private fun Action(text: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    Text(
        text = text,
        modifier = modifier.clip(AssisterTheme.shapes.control).background(if (primary) colors.accent else colors.surfaceMuted)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = AssisterSpacing.toast, vertical = AssisterSpacing.s),
        style = AssisterTheme.typography.bodyStrong,
        color = if (primary) colors.onAccent else colors.textPrimary)
}

@Suppress("DEPRECATION")
@Composable
internal fun ConflictPanel(state: SyncUiState, send: (SyncIntent) -> Unit) {
    val item = state.selected ?: return
    val conflict = item.conflict
    val week = item.week
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val shape = AssisterTheme.shapes.dialog
    val focus = remember { FocusRequester() }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var notice by remember(item.id) { mutableStateOf<String?>(null) }
    val text = conflict?.text
    LaunchedEffect(item.id, state.resolving) { if (!state.resolving) focus.requestFocus() }
    Column(
        modifier = Modifier.width(AssisterSizes.Desktop.conflictDialogWidth).height(AssisterSizes.Desktop.conflictDialogHeight)
            .background(colors.surfaceRaised, shape).border(AssisterSizes.Stroke.hairline, colors.borderDefault, shape)
            .onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    send(SyncIntent.DismissConflict)
                    true
                } else false
            }.padding(AssisterSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.toast),
        content = {
            Text("КОНФЛИКТ · ПРАВКА НЕ ПРИМЕНЕНА", style = type.label, color = colors.warning)
            if (week != null) {
                Text("Неделя уже закрыта", style = type.panelTitle, color = colors.textPrimary)
                Text(
                    text = "«${item.title}»",
                    style = type.body,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("Исходная неделя · ${week.original}", style = type.body, color = colors.textSecondary)
                Text(
                    text = "Переместить в ${week.destination}?",
                    style = type.body,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("При отмене карточка останется на месте.", style = type.body, color = colors.textSecondary)
                Spacer(Modifier.weight(1f))
                state.conflictError?.let { Text(it, style = type.label, color = colors.warning) }
                if (!state.resolving) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast)) {
                        Action("Позже", Modifier.focusRequester(focus)) { send(SyncIntent.DismissConflict) }
                        Action("Отмена") { send(SyncIntent.DecideWeek(item.id, false)) }
                        Action("Переместить", primary = true) { send(SyncIntent.DecideWeek(item.id, true)) }
                    }
                }
                return@Column
            }
            if (conflict == null) return@Column
            Text("Карточку удалили на другом устройстве", style = type.panelTitle, color = colors.textPrimary)
            val name = if (item.title.length > 70) item.title.take(70) + "…" else item.title
            Text(
                text = "«$name» удалена ${conflict.deleted}. Правка «${item.action}» не применена." +
                    if (text == null) "" else " Текст сохранён.",
                style = type.body,
                color = colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().background(colors.bgSunken, AssisterTheme.shapes.item)
                    .padding(AssisterSpacing.toast),
                verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
                content = {
                    Meta(if (text == null) item.time else "ВАШ ТЕКСТ · ${item.time}")
                    key(item.id) {
                        Text(
                            text = text?.ifEmpty { "Пустой текст" } ?: item.action,
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            style = type.body,
                            color = colors.textPrimary,
                        )
                    }
                },
            )
            val message = when {
                state.resolving -> "Сохранение…"
                state.conflictError != null -> state.conflictError
                state.confirmInbox -> "Прежняя колонка недоступна. Создать карточку во Входящих?"
                conflict.created -> "Новая карточка уже создана."
                else -> notice
            }
            message?.let { Meta(it) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
                content = {
                    Action("Закрыть", Modifier.focusRequester(focus)) { send(SyncIntent.DismissConflict) }
                    Spacer(Modifier.weight(1f))
                    if (text != null) {
                        Action("Скопировать текст") {
                            notice = try {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                                "Текст скопирован"
                            } catch (_: Exception) {
                                "Не удалось скопировать текст"
                            }
                        }
                        if (!conflict.created) {
                            Action(if (state.confirmInbox) "Создать во Входящих" else "Создать новую карточку", primary = true) {
                                send(SyncIntent.CreateCard(item.id))
                            }
                        }
                    }
                },
            )
        },
    )
}

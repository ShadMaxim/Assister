package app.assister.sync.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.*
import app.assister.sync.api.*
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class MobileSyncUi : SyncUi {
    @Composable
    override fun Content(component: SyncComponent, options: SyncPlacement, modifier: Modifier) {
        if (options != SyncPlacement.Settings) return
        val state by component.uiState.collectAsState()
        SyncSection(state, component::onIntent, modifier)
    }
}

@Composable
internal fun SyncSection(state: SyncUiState, send: (SyncIntent) -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val statusColor = when (state.tone) {
        SyncTone.Ok -> colors.accent
        SyncTone.Error -> colors.danger
        SyncTone.Waiting -> colors.warning
        SyncTone.Neutral -> colors.textPrimary
    }
    Column(
        modifier = modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(AssisterSpacing.m),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        content = content@{
            Text("СИНХРОНИЗАЦИЯ", style = type.label, color = colors.textMuted)
            Text(state.label, style = type.bodyStrong, color = statusColor)
            Text(state.detail, style = type.body, color = colors.textSecondary)
            if (state.email != null && !state.refreshOnly && !state.busy && !state.importBusy && state.preview == null && state.selected == null) {
                Action(if (state.automatic) "Выключить автообмен" else "Включить автообмен") {
                    send(SyncIntent.SetAutomatic(!state.automatic))
                }
            }
            state.lastSuccess?.let { Text("Последний успех · $it", style = type.caption, color = colors.textSecondary) }
            state.importNotice?.let { Text(it, style = type.body, color = colors.textPrimary) }
            state.importMessage?.let { Text(it, style = type.body, color = colors.textSecondary) }
            if (state.busy || state.importBusy) {
                if (state.importBusy) Text("Подготовка копии…", style = type.body, color = colors.textSecondary)
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.track)
                return@content
            }
            val preview = state.preview
            if (preview != null && state.canImport) {
                Text("Добавить в аккаунт ${state.email}", style = type.bodyStrong, color = colors.textPrimary)
                if (preview.names.isNotEmpty()) Text(preview.names.joinToString(), style = type.body, color = colors.textPrimary)
                Text(
                    text = "Проектов — ${preview.names.size}, карточек — ${preview.cards}, архивных недель — ${preview.weeks}.",
                    style = type.body,
                    color = colors.textSecondary,
                )
                Text(
                    text = "Оригинал останется на устройстве. Копия отправится при следующей синхронизации. Если ID или архивные недели совпадут, перенос отменится.",
                    style = type.caption,
                    color = colors.textSecondary,
                )
                Action("Подготовить копию") { send(SyncIntent.ConfirmImport) }
                Action("Отмена") { send(SyncIntent.CancelImport) }
            } else {
                state.selected?.let {
                    ConflictActions(it, state, send)
                    return@content
                }
                state.sendLabel?.let { Action(it) { send(SyncIntent.Send()) } }
                if (state.canImport) Action("Добавить локальные проекты") { send(SyncIntent.PreviewImport) }
                if (state.canDiscardImport) Action("Убрать отклонённую копию из очереди") { send(SyncIntent.DiscardRejectedImport) }
                state.changes.forEach { change ->
                    change.error?.let {
                        Text("${change.title} · $it", color = colors.danger, style = type.caption)
                        if (change.conflict != null || change.week != null) {
                            Action("Открыть конфликт") { send(SyncIntent.ShowConflict(change.id)) }
                        }
                        if (change.retry) Action("Повторить отправку изменения") { send(SyncIntent.Send(change.id)) }
                    }
                }
            }
        },
    )
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
        content = {
            Text(label, style = AssisterTheme.typography.bodyStrong, color = AssisterTheme.colors.accent)
        },
    )
}

@Composable
private fun ConflictActions(item: ChangeItem, state: SyncUiState, send: (SyncIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Text(item.title, style = type.bodyStrong, color = colors.textPrimary)
    state.conflictError?.let { Text(it, color = colors.danger, style = type.body) }
    if (state.resolving) {
        Text("Сохранение…", style = type.body, color = colors.textSecondary)
        return
    }
    item.week?.let { week ->
        Text(
            text = "Неделя ${week.original} уже закрыта. Переместить в ${week.destination}?",
            style = type.body,
            color = colors.textSecondary,
        )
        Action("Переместить") { send(SyncIntent.DecideWeek(item.id, true)) }
        Action("Оставить на месте") { send(SyncIntent.DecideWeek(item.id, false)) }
    }
    item.conflict?.let { conflict ->
        Text(
            text = "Карточка удалена ${conflict.deleted}. Правка «${item.action}» не применена.",
            style = type.body,
            color = colors.textSecondary,
        )
        conflict.text?.let { text ->
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(text, style = type.body, color = colors.textPrimary)
            }
            if (!conflict.created) {
                val label = if (state.confirmInbox) "Прежняя колонка недоступна. Создать во Входящих?" else "Создать карточку"
                Action(label) { send(SyncIntent.CreateCard(item.id)) }
            }
        }
    }
    Action("Закрыть") { send(SyncIntent.DismissConflict) }
}

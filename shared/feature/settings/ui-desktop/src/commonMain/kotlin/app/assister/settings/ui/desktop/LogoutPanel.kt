package app.assister.settings.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.LogoutDialog

internal fun changeCount(count: Int, accusative: Boolean = false): String {
    val noun = when {
        count % 100 in 11..14 -> "правок"
        count % 10 == 1 -> if (accusative) "правку" else "правка"
        count % 10 in 2..4 -> "правки"
        else -> "правок"
    }
    return "$count $noun"
}

@Composable
internal fun LogoutPanel(
    dialog: LogoutDialog,
    cancel: () -> Unit,
    waitForSync: () -> Unit,
    discard: (Set<String>) -> Unit,
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val shape = AssisterTheme.shapes.popover
    val control = AssisterTheme.shapes.control
    val count = dialog.changes.size
    Column(
        modifier = Modifier.width(AssisterSizes.Desktop.conflictDialogWidth)
            .heightIn(max = AssisterSizes.Desktop.syncDialogHeight)
            .background(colors.surfaceRaised, shape).border(AssisterSizes.Stroke.hairline, colors.borderDefault, shape)
            .padding(AssisterSpacing.xxl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("В ОЧЕРЕДИ " + changeCount(count).uppercase(), Modifier.weight(1f), color = colors.warning, style = type.label)
                Text(
                    text = "Отмена",
                    modifier = Modifier.clip(control).clickable(role = Role.Button, onClick = cancel).padding(AssisterSpacing.xs),
                    color = colors.textSecondary,
                    style = type.body,
                )
            }
            Text(
                text = if (dialog.global) "Выход на всех устройствах" else if (dialog.waiting) "Синхронизация перед выходом" else "Выйти, не дождавшись синхронизации?",
                color = colors.textPrimary,
                style = type.panelTitle,
            )
            Text(
                text = if (dialog.waiting) "После подтверждения всех правок сервером вы выйдете из аккаунта."
                else "Сервер ещё не подтвердил эти правки. Если выйти сейчас, они удалятся с устройства, а доски аккаунта скроются.",
                color = colors.textSecondary,
                style = type.body,
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).background(colors.bgSunken, control)
                    .border(AssisterSizes.Stroke.hairline, colors.borderDefault, control),
                contentPadding = PaddingValues(AssisterSpacing.toast),
                verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
                content = {
                    items(dialog.changes, key = { it.id }) { change ->
                        Text("${change.title} · ${change.action}", color = colors.textMuted, style = type.meta)
                    }
                },
            )
            dialog.error?.let { Text(it, color = colors.danger, style = type.caption) }
            if (dialog.waiting) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.track)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    val button = Modifier.weight(1f).heightIn(min = AssisterSizes.Desktop.projectButtonHeight).clip(control)
                    Box(
                        modifier = button.border(AssisterSizes.Stroke.hairline, colors.danger, control)
                            .clickable(role = Role.Button) { discard(dialog.changes.map { it.id }.toSet()) },
                        contentAlignment = Alignment.Center,
                        content = {
                            Text("Выйти и потерять " + changeCount(count, true), color = colors.danger, style = type.body)
                        },
                    )
                    Box(
                        modifier = button.background(colors.accent).clickable(role = Role.Button, onClick = waitForSync),
                        contentAlignment = Alignment.Center,
                        content = {
                            Text("Дождаться синхронизации", color = colors.onAccent, style = type.bodyStrong)
                        },
                    )
                }
            }
        },
    )
}

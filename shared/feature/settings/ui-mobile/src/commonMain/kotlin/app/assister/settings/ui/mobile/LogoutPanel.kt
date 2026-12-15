package app.assister.settings.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.LogoutDialog
import app.assister.settings.ui.account.changeCount

@Composable
internal fun LogoutPanel(
    dialog: LogoutDialog,
    cancel: () -> Unit,
    waitForSync: () -> Unit,
    discard: (Set<String>) -> Unit,
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val button = Modifier.fillMaxWidth()
    Column(
        modifier = Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card)
            .padding(AssisterSpacing.l),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        content = {
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
                content = {
                    item {
                        Text(
                            text = if (dialog.global) "Выход на всех устройствах" else "Выход из аккаунта",
                            color = colors.textPrimary,
                            style = type.panelTitle,
                        )
                        Text(
                            text = if (dialog.waiting) "После подтверждения всех правок сервером вы выйдете из аккаунта."
                            else "В очереди " + changeCount(dialog.changes.size) + ". Если выйти сейчас, эти правки удалятся с устройства.",
                            color = colors.textSecondary,
                            style = type.body,
                        )
                        dialog.error?.let { Text(it, color = colors.danger, style = type.caption) }
                    }
                    items(dialog.changes, key = { it.id }) {
                        Text("${it.title} · ${it.action}", color = colors.textMuted, style = type.meta)
                    }
                },
            )
            if (dialog.waiting) {
                LinearProgressIndicator(button, color = colors.accent, trackColor = colors.track)
            } else {
                Text(
                    text = "Дождаться синхронизации",
                    modifier = button.background(colors.accent, AssisterTheme.shapes.control)
                        .clickable(role = Role.Button, onClick = waitForSync).padding(AssisterSpacing.l),
                    color = colors.onAccent,
                    style = type.bodyStrong,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Выйти и потерять " + changeCount(dialog.changes.size, true),
                    modifier = button.clickable(role = Role.Button) { discard(dialog.changes.map { it.id }.toSet()) }
                        .padding(AssisterSpacing.l),
                    color = colors.danger,
                    style = type.body,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = "Отмена",
                modifier = button.clickable(role = Role.Button, onClick = cancel).padding(AssisterSpacing.l),
                color = colors.textSecondary,
                style = type.body,
                textAlign = TextAlign.Center,
            )
        },
    )
}

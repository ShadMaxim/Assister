package app.assister.settings.ui.account

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.Dialog
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsState

fun changeCount(count: Int, accusative: Boolean = false): String {
    val noun = when {
        count % 100 in 11..14 -> "правок"
        count % 10 == 1 -> if (accusative) "правку" else "правка"
        count % 10 in 2..4 -> "правки"
        else -> "правок"
    }
    return "$count $noun"
}

@Composable
fun DeletionWindow(state: SettingsState, component: SettingsComponent) {
    if (state.deletion == null || state.accountEmail == null) return
    Dialog(onDismissRequest = { if (!state.accountBusy) component.cancelDeletion() }) {
        DeletionPanel(state, component)
    }
}

@Composable
fun DeletionPanel(state: SettingsState, component: SettingsComponent) {
    val dialog = state.deletion ?: return
    val email = state.accountEmail ?: return
    val count = dialog.ids.size
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val enabled = !state.accountBusy && !state.exportBusy
    Column(
        modifier = Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card)
            .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.card)
            .verticalScroll(rememberScrollState()).padding(AssisterSpacing.m),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        content = {
            Text(if (dialog.confirm) "Подтвердите удаление" else "Удалить аккаунт?", style = type.bodyStrong, color = colors.textPrimary)
            Text(email, color = colors.textSecondary, style = type.body)
            if (!dialog.confirm) {
                Text(
                    text = "Проекты, карточки, архив и история будут удалены без возможности восстановления. Вы выйдете на всех устройствах.",
                    color = colors.textPrimary,
                    style = type.body,
                )
                Text(
                    text = "База этого аккаунта на устройстве будет удалена. Отдельный локальный профиль сохранится.",
                    color = colors.textSecondary,
                    style = type.body,
                )
                if (count > 0) Text("Без синхронизации вы потеряете " + changeCount(count, true) + ".", color = colors.danger, style = type.bodyStrong)
                DeletionAction(if (state.exportBusy) "Выгружаем…" else "Выгрузить JSON", enabled, action = component::exportProfile)
                state.exportPath?.let { Text("Сохранено в $it", style = type.caption, color = colors.textSecondary) }
                state.exportError?.let { Text(it, style = type.caption, color = colors.danger) }
                DeletionAction("Продолжить", enabled, action = component::confirmDeletion)
            } else if (state.accountBusy) {
                Text("Проверяем подтверждение и удаляем аккаунт…", color = colors.textPrimary, style = type.body)
            } else {
                var password by remember(email) { mutableStateOf("") }
                var accepted by remember(dialog) { mutableStateOf(false) }
                Text("Введите пароль аккаунта", color = colors.textPrimary, style = type.body)
                BasicTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    textStyle = type.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.fillMaxWidth().border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control)
                        .padding(AssisterSpacing.m),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().toggleable(accepted, role = Role.Checkbox) { accepted = it }.padding(vertical = AssisterSpacing.s),
                    horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
                    content = {
                        Text(if (accepted) "☑" else "☐", color = colors.textPrimary, style = type.bodyStrong)
                        Text(
                            text = "Я понимаю, что аккаунт и все его данные будут удалены без возможности восстановления.",
                            color = colors.textPrimary,
                            style = type.body,
                        )
                    },
                )
                state.accountError?.let { Text(it, color = colors.danger, style = type.body) }
                val label = if (count == 0) "Удалить аккаунт" else "Удалить аккаунт и потерять " + changeCount(count, true)
                DeletionAction(label, enabled && password.isNotEmpty() && accepted, danger = true) {
                    component.deleteAccount(password)
                    password = ""
                    accepted = false
                }
            }
            if (!state.accountBusy) DeletionAction("Отмена", true, action = component::cancelDeletion)
        },
    )
}

@Composable
internal fun DeletionAction(label: String, enabled: Boolean, danger: Boolean = false, action: () -> Unit) {
    val colors = AssisterTheme.colors
    val ink = if (!enabled) colors.textMuted else if (danger) colors.danger else colors.textPrimary
    Box(
        modifier = Modifier.fillMaxWidth().border(
            width = AssisterSizes.Stroke.hairline,
            color = if (enabled && danger) colors.danger else colors.borderStrong,
            shape = AssisterTheme.shapes.control,
        )
            .clickable(enabled = enabled, role = Role.Button, onClick = action)
            .heightIn(min = AssisterSizes.Android.touchTarget).padding(AssisterSpacing.s),
        contentAlignment = Alignment.Center,
        content = {
            Text(label, color = ink, style = AssisterTheme.typography.bodyStrong)
        },
    )
}

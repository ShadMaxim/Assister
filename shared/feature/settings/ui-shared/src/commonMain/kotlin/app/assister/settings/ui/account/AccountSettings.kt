package app.assister.settings.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.SettingsState

/** Поля пароля не сохраняются при пересоздании экрана и не входят в состояние Store. */
@Composable
fun AccountSettings(state: SettingsState, onSignIn: (String, String) -> Unit, onSignOut: () -> Unit, manualSync: Boolean = false, onGlobalExit: () -> Unit, onData: () -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(AssisterSpacing.m)) {
        Text("Аккаунт", color = colors.textPrimary, style = type.bodyStrong)
        val accountEmail = state.accountEmail
        if (accountEmail != null) {
            var confirming by remember(accountEmail) { mutableStateOf(false) }
            if (confirming && !state.accountBusy) {
                androidx.compose.ui.window.Dialog(onDismissRequest = { confirming = false }) {
                    GlobalExitPanel(
                        cancel = { confirming = false },
                        confirm = { confirming = false; onGlobalExit() },
                    )
                }
            }
            Text(accountEmail, color = colors.textSecondary, style = type.body)
            val syncLabel = when {
                !manualSync -> "Синхронизация пока недоступна"
                state.workspaceReady == null -> "Статус синхронизации неизвестен"
                state.workspaceReady == true -> "Ручная синхронизация"
                else -> "Рабочее пространство не готово"
            }
            Text(syncLabel + (state.revision?.let { " · ревизия $it" } ?: ""), color = colors.textSecondary, style = type.meta)
            Box(
                modifier = Modifier.padding(top = AssisterSpacing.s)
                    .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control)
                    .clickable(enabled = !state.accountBusy, role = Role.Button, onClick = onSignOut)
                    .heightIn(min = if (AssisterTheme.formFactor == app.assister.core.ui.theme.AssisterFormFactor.Desktop) AssisterSizes.Desktop.quickAddButton else AssisterSizes.Android.touchTarget)
                    .padding(horizontal = AssisterSpacing.toast),
                contentAlignment = Alignment.Center,
                content = {
                    Text(if (state.accountBusy) "Выходим…" else "Выйти", color = colors.textPrimary, style = type.body)
                },
            )
            Text(
                text = "Выйти на всех устройствах",
                color = colors.textPrimary,
                style = type.body,
                modifier = Modifier.padding(top = AssisterSpacing.s)
                    .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control)
                    .clickable(enabled = !state.accountBusy, role = Role.Button) { confirming = true }
                    .heightIn(min = if (AssisterTheme.formFactor == app.assister.core.ui.theme.AssisterFormFactor.Desktop) AssisterSizes.Desktop.quickAddButton else AssisterSizes.Android.touchTarget)
                    .padding(horizontal = AssisterSpacing.toast, vertical = AssisterSpacing.s),
            )
        } else {
            if (state.accountDeleted) Text("Аккаунт удалён", color = colors.textPrimary, style = type.bodyStrong)
            Text("Локальный профиль", color = colors.textPrimary, style = type.bodyStrong)
            Text("Данные хранятся только на этом устройстве.", color = colors.textSecondary, style = type.caption)
            Text("Вход в существующий аккаунт", color = colors.textSecondary, style = type.caption)
            PasswordSignIn(state.accountBusy, onSignIn)
        }
        Text(
            text = "Перейти к данным",
            color = colors.accent,
            style = type.bodyStrong,
            modifier = Modifier.clickable(role = Role.Button, onClick = onData).padding(vertical = AssisterSpacing.m))
        state.accountError?.let { Text(it, color = colors.danger, style = type.caption) }
    }
}

@Composable
fun PasswordSignIn(busy: Boolean, onSignIn: (String, String) -> Unit) {
    if (!app.assister.core.auth.AssisterAuthConfig.configured) {
        Text("Облачный вход не настроен. Можно работать локально.", color = AssisterTheme.colors.warning, style = AssisterTheme.typography.caption)
        return
    }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val enabled = !busy && email.isNotBlank() && password.isNotEmpty()
    BasicTextField(
        value = email,
        onValueChange = { email = it },
        singleLine = true,
        enabled = !busy,
        textStyle = type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth().padding(top = AssisterSpacing.s).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control).padding(AssisterSpacing.s),
        decorationBox = { field -> Box { if (email.isEmpty()) Text("Email", color = colors.textMuted, style = type.body); field() } },
    )
    BasicTextField(
        value = password,
        onValueChange = { password = it },
        singleLine = true,
        enabled = !busy,
        textStyle = type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().padding(top = AssisterSpacing.s).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control).padding(AssisterSpacing.s),
        decorationBox = { field -> Box { if (password.isEmpty()) Text("Пароль", color = colors.textMuted, style = type.body); field() } },
    )
    Text(
        text = if (busy) "Входим…" else "Войти",
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button) {
            val enteredPassword = password
            password = ""
            onSignIn(email.trim(), enteredPassword)
        }.padding(vertical = AssisterSpacing.m),
        color = if (enabled) colors.accent else colors.textMuted,
        style = type.bodyStrong,
    )
}

@Composable
fun DeleteAccountRow(state: SettingsState, onDelete: () -> Unit) {
    if (state.accountEmail == null) return
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Row(Modifier.fillMaxWidth().padding(top = AssisterSpacing.m), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = AssisterSpacing.s)) {
            Text("Удалить аккаунт", color = colors.danger, style = type.bodyStrong)
            Text(
                text = "Подтвердите вход паролем. Данные на сервере удалятся без возможности восстановления.",
                color = colors.textSecondary,
                style = type.caption,
            )
        }
        Text(
            text = "Удалить…",
            style = type.body,
            color = if (state.accountBusy) colors.textMuted else colors.danger,
            modifier = Modifier.border(AssisterSizes.Stroke.hairline, colors.danger, AssisterTheme.shapes.control)
                .clickable(enabled = !state.accountBusy, role = Role.Button, onClick = onDelete)
                .heightIn(min = AssisterSizes.Android.touchTarget)
                .padding(horizontal = AssisterSpacing.toast, vertical = AssisterSpacing.s),
        )
    }
}

@Composable
fun GlobalExitPanel(cancel: () -> Unit, confirm: () -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(AssisterSpacing.m)) {
        Text("Выйти на всех устройствах?", color = colors.textPrimary, style = type.bodyStrong)
        Text(
            text = "На этом устройстве вы выйдете сразу после ответа сервера, на остальных — при следующей проверке сессии. Для продолжения работы потребуется снова войти.",
            color = colors.textSecondary,
            style = type.body,
            modifier = Modifier.padding(vertical = AssisterSpacing.m),
        )
        Text(
            text = "Выйти на всех устройствах",
            color = colors.danger,
            style = type.bodyStrong,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = confirm).padding(AssisterSpacing.m),
        )
        Text(
            text = "Отмена",
            color = colors.textPrimary,
            style = type.body,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = cancel).padding(AssisterSpacing.m),
        )
    }
}

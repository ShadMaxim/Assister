package app.assister.settings.ui.account

import app.assister.core.auth.RecoveryAction
import app.assister.core.auth.AccountStatus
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
fun AccountSettings(state: SettingsState, onSignIn: (String, String) -> Unit, onSignOut: () -> Unit, manualSync: Boolean = false, onGlobalExit: () -> Unit, onData: () -> Unit, onRegister: (String, String) -> Unit = { _, _ -> }, onRecover: (RecoveryAction) -> Unit = {}, onRequestCode: (String) -> Unit = {}, onVerifyCode: (String, String) -> Unit = { _, _ -> }, onGoogle: (Boolean) -> Unit = {}) {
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
            state.google?.let { GoogleAction(it, state.accountBusy, onGoogle) }
            PasswordSignIn(state.accountBusy, onSignIn, onRegister, state.confirmationEmail, state.recovery, onRecover, state.emailCode, onRequestCode, onVerifyCode)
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
fun PasswordSignIn(
    busy: Boolean,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String) -> Unit,
    confirmationEmail: String?,
    recovery: AccountStatus.Recovery?,
    onRecover: (RecoveryAction) -> Unit,
    emailCode: app.assister.core.auth.EmailCodeState?,
    onRequestCode: (String) -> Unit,
    onVerifyCode: (String, String) -> Unit = { _, _ -> },
) {
    if (!app.assister.core.auth.AssisterAuthConfig.configured) {
        Text("Облачный вход не настроен. Можно работать локально.", color = AssisterTheme.colors.warning, style = AssisterTheme.typography.caption)
        return
    }
    var email by remember { mutableStateOf(confirmationEmail.orEmpty()) }
    var codeMode by remember { mutableStateOf(false) }
    var recovering by remember { mutableStateOf(false) }
    var hasLink by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(recovery) {
        if (recovery != null) {
            email = recovery.email
            recovering = !recovery.changed
            hasLink = recovering
        }
    }
    var registering by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(confirmationEmail) {
        if (confirmationEmail != null) {
            registering = false
            email = confirmationEmail
        }
    }
    var repeatPassword by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val actionModifier = if (AssisterTheme.formFactor == app.assister.core.ui.theme.AssisterFormFactor.Mobile) {
        Modifier.heightIn(min = AssisterSizes.Android.touchTarget)
    } else Modifier
    if (codeMode && emailCode != null) {
        EmailCodeForm(
            state = emailCode,
            email = email,
            busy = busy,
            change = { email = it },
            request = onRequestCode,
            verify = onVerifyCode,
            cancel = { codeMode = false },
        )
        return
    }
    if (recovering) {
        RecoveryForm(
            email = email,
            busy = busy,
            hasLink = hasLink,
            onEmail = { email = it },
            onLink = { hasLink = it },
            submit = onRecover,
            cancel = { recovering = false; hasLink = false },
        )
        return
    }
    if (recovery?.changed == true && !registering && email.trim().equals(recovery.email, true)) {
        Text("Пароль изменён. Войдите с новым паролем.", color = colors.accent, style = type.caption)
    }
    val validation = when {
        !registering -> null
        email.isNotEmpty() && !app.assister.core.auth.validRegistrationEmail(email) -> "Проверьте адрес электронной почты."
        password.isNotEmpty() && password.length < 8 -> "Пароль должен содержать минимум 8 символов."
        repeatPassword.isNotEmpty() && repeatPassword != password -> "Пароли не совпадают."
        else -> null
    }
    val enabled = !busy && email.isNotBlank() && password.isNotEmpty() &&
        (!registering || (validation == null && password == repeatPassword))
    Text(
        text = if (registering) "Регистрация" else "Вход в аккаунт",
        color = colors.textPrimary,
        style = type.bodyStrong,
        modifier = Modifier.padding(top = AssisterSpacing.m),
    )
    if (registering) {
        Text(
            text = "Придумайте пароль из 8 или более символов. Подтвердите адрес по ссылке из письма.",
            color = colors.textSecondary,
            style = type.caption,
        )
    } else if (confirmationEmail != null && email.trim().equals(confirmationEmail, true)) {
        Text(
            text = "Проверьте почту. Для нового аккаунта откройте ссылку из письма, затем вернитесь и войдите. Если аккаунт уже есть, войдите с прежним паролем.",
            color = colors.textSecondary,
            style = type.caption,
        )
    }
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
    PasswordField(password, "Пароль", busy) { password = it }
    if (registering) {
        PasswordField(repeatPassword, "Повторите пароль", busy) { repeatPassword = it }
        validation?.let { Text(it, color = colors.danger, style = type.caption) }
    }
    Text(
        text = when {
            registering && busy -> "Создаём аккаунт…"
            registering -> "Зарегистрироваться"
            busy -> "Входим…"
            else -> "Войти"
        },
        modifier = actionModifier.clickable(enabled = enabled, role = Role.Button) {
            if (!enabled) return@clickable
            val enteredPassword = password
            password = ""
            repeatPassword = ""
            if (registering) onRegister(email.trim(), enteredPassword) else onSignIn(email.trim(), enteredPassword)
        }.padding(vertical = AssisterSpacing.m),
        color = if (enabled) colors.accent else colors.textMuted,
        style = type.bodyStrong,
    )
    if (!registering && emailCode != null) {
        Text(
            text = "Получить код на почту",
            color = colors.accent,
            style = type.body,
            modifier = actionModifier.clickable(enabled = !busy, role = Role.Button) {
                password = ""
                if (email.isBlank()) email = emailCode.email
                codeMode = true
            }.padding(vertical = AssisterSpacing.m),
        )
    }
    if (!registering) {
        Text(
            text = "Забыли пароль?",
            color = if (busy) colors.textMuted else colors.accent,
            style = type.body,
            modifier = actionModifier.clickable(enabled = !busy, role = Role.Button) {
                password = ""
                recovering = true
            }.padding(vertical = AssisterSpacing.m),
        )
    }
    Text(
        text = if (registering) "Вернуться ко входу" else "Создать аккаунт",
        color = if (busy) colors.textMuted else colors.accent,
        style = type.body,
        modifier = actionModifier.clickable(enabled = !busy, role = Role.Button) {
            password = ""
            repeatPassword = ""
            registering = !registering
        }.padding(vertical = AssisterSpacing.m),
    )
}

@Composable
private fun RecoveryForm(
    email: String,
    busy: Boolean,
    hasLink: Boolean,
    onEmail: (String) -> Unit,
    onLink: (Boolean) -> Unit,
    submit: (RecoveryAction) -> Unit,
    cancel: () -> Unit,
) {
    var link by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Text("Восстановление пароля", color = colors.textPrimary, style = type.bodyStrong)
    val instruction = if (hasLink) {
        "Если аккаунт существует, проверьте почту. Скопируйте ссылку из письма, не открывая её, и вставьте ниже."
    } else "Укажите почту аккаунта. Мы отправим ссылку для смены пароля."
    Text(instruction, color = colors.textSecondary, style = type.caption)
    BasicTextField(
        value = email,
        onValueChange = onEmail,
        singleLine = true,
        enabled = !busy,
        textStyle = type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth().padding(top = AssisterSpacing.s).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control).padding(AssisterSpacing.s),
        decorationBox = { field -> Box { if (email.isEmpty()) Text("Email", color = colors.textMuted, style = type.body); field() } },
    )
    if (hasLink) {
        PasswordField(link, "Ссылка из письма", busy) { link = it }
        PasswordField(password, "Новый пароль от 8 символов", busy) { password = it }
        PasswordField(repeat, "Повторите пароль", busy) { repeat = it }
    }
    val error = when {
        email.isNotEmpty() && !app.assister.core.auth.validRegistrationEmail(email) -> "Проверьте адрес электронной почты."
        password.isNotEmpty() && password.length < 8 -> "Минимум 8 символов."
        repeat.isNotEmpty() && password != repeat -> "Пароли не совпадают."
        else -> null
    }
    error?.let { Text(it, color = colors.danger, style = type.caption) }
    val ready = !busy && error == null && email.isNotBlank() &&
        (!hasLink || (link.isNotBlank() && password.isNotEmpty() && repeat == password))
    @Composable fun action(label: String, enabled: Boolean, click: () -> Unit) {
        Text(
            text = label,
            color = if (enabled) colors.accent else colors.textMuted,
            style = type.bodyStrong,
            modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = click)
                .heightIn(min = AssisterSizes.Android.touchTarget).padding(vertical = AssisterSpacing.m),
        )
    }
    action(if (busy) "Подождите…" else if (hasLink) "Изменить пароль" else "Отправить письмо", ready) {
        if (ready) {
            val value = if (hasLink) RecoveryAction.Reset(email.trim(), link, password) else RecoveryAction.Request(email.trim())
            link = ""
            password = ""
            repeat = ""
            submit(value)
        }
    }
    action(if (hasLink) "Запросить новое письмо" else "У меня есть ссылка", !busy) {
        link = ""
        password = ""
        repeat = ""
        onLink(!hasLink)
    }
    action("Вернуться ко входу", !busy, cancel)
}

@Composable
private fun PasswordField(value: String, label: String, busy: Boolean, change: (String) -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    BasicTextField(
        value = value,
        onValueChange = change,
        singleLine = true,
        enabled = !busy,
        textStyle = type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().padding(top = AssisterSpacing.s).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control).padding(AssisterSpacing.s),
        decorationBox = { field -> Box { if (value.isEmpty()) Text(label, color = colors.textMuted, style = type.body); field() } },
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

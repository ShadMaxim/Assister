package app.assister.settings.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import app.assister.core.auth.EmailCodeError
import app.assister.core.auth.EmailCodeState
import app.assister.core.auth.validRegistrationEmail
import app.assister.core.ui.theme.*

@Composable
internal fun EmailCodeForm(
    state: EmailCodeState,
    email: String,
    busy: Boolean,
    change: (String) -> Unit,
    request: (String) -> Unit,
    verify: (String, String) -> Unit,
    cancel: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val address = email.trim()
    val current = state.takeIf { address.equals(it.email, ignoreCase = true) }
    val wait = current?.retrySeconds ?: 0
    val valid = validRegistrationEmail(address)
    val enabled = valid && !busy && !state.sending && wait == 0
    var editing by remember(state.sending) { mutableStateOf(false) }
    val confirming = current?.sent == true && current.canVerify
    if (confirming && !editing) {
        CodeConfirmation(
            state = state,
            busy = busy || state.verifying,
            verify = { verify(address, it) },
            request = { request(address) },
            edit = { editing = true },
            cancel = cancel,
        )
        return
    }
    Text("Код из письма", style = type.bodyStrong, color = colors.textPrimary)
    val note = if (state.canVerify) "Тестовый режим. Письма не отправляются." else "Тестовый режим. Письмо не отправляется, ввод кода пока недоступен."
    Text(note, style = type.caption, color = colors.textSecondary)
    BasicTextField(
        value = email,
        onValueChange = change,
        singleLine = true,
        enabled = !busy && !state.sending,
        textStyle = type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth().padding(vertical = AssisterSpacing.s)
            .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control).padding(AssisterSpacing.m),
        decorationBox = { field -> Box { if (email.isEmpty()) Text("Email аккаунта", color = colors.textMuted, style = type.body); field() } },
    )
    val error = when {
        email.isNotEmpty() && !valid -> "Проверьте адрес электронной почты."
        current?.expired == true -> "Срок действия кода истёк. Запросите новый."
        else -> when (current?.error) {
            EmailCodeError.Incorrect, EmailCodeError.InvalidResponse -> null
            EmailCodeError.InvalidEmail -> "Проверьте адрес электронной почты."
            EmailCodeError.Network -> "Нет связи с сервером. Проверьте подключение и повторите запрос."
            EmailCodeError.Delivery -> "Не удалось отправить код. Проверьте адрес или войдите по паролю."
            EmailCodeError.RateLimited -> "Слишком много запросов. Попробуйте позже."
            null -> null
        }
    }
    if (error != null) {
        Text(error, style = type.caption, color = colors.danger)
    } else if (current?.sent == true) {
        Text("Запрос принят. Код из ${EmailCodeState.DIGITS} цифр действует ${EmailCodeState.VALID_SECONDS / 60} минут.", style = type.body, color = colors.textPrimary)
    }
    val button = if (AssisterTheme.formFactor == AssisterFormFactor.Mobile) Modifier.heightIn(min = AssisterSizes.Android.touchTarget) else Modifier
    Text(
        text = when {
            state.sending -> "Отправляем…"
            wait > 0 -> "Повторить через $wait с"
            current?.sent == true || current?.error != null -> "Отправить ещё раз"
            else -> "Отправить код"
        },
        style = type.bodyStrong,
        color = if (enabled) colors.accent else colors.textMuted,
        modifier = button.clickable(enabled = enabled, role = Role.Button) {
            if (enabled) request(address)
        }.padding(vertical = AssisterSpacing.m),
    )
    if (confirming) {
        Text("К вводу кода", Modifier.clickable(role = Role.Button) { editing = false }.padding(vertical = AssisterSpacing.s), color = colors.accent)
    }
    Text(
        text = "Вернуться ко входу",
        style = type.body,
        color = colors.accent,
        modifier = button.clickable(role = Role.Button, onClick = cancel).padding(vertical = AssisterSpacing.m),
    )
}

@Composable
private fun CodeConfirmation(
    state: EmailCodeState,
    busy: Boolean,
    verify: (String) -> Unit,
    request: () -> Unit,
    edit: () -> Unit,
    cancel: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var digits by remember(state.email, state.expired) { mutableStateOf("") }
    val ready = !busy && !state.expired && digits.length == EmailCodeState.DIGITS
    fun submit() {
        if (!ready || digits.length != EmailCodeState.DIGITS) return
        val entered = digits
        digits = ""
        verify(entered)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = AssisterSpacing.m), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
        Text("← Изменить email", Modifier.clickable(enabled = !busy, role = Role.Button, onClick = edit), color = colors.textSecondary, style = type.body)
        Text("Код из письма", style = type.screenTitle, color = colors.textPrimary)
        Text("Для ${state.email} · код действует ${EmailCodeState.VALID_SECONDS / 60} минут", style = type.body, color = colors.textSecondary)
        Text("Тестовый код 123456. Письмо не отправляется.", style = type.caption, color = colors.textSecondary)
        if (!state.expired) {
            CodeInput(digits, !busy, { digits = it }, ::submit)
        }
        val message = when {
            state.expired -> "Код устарел. Запросите новый код."
            state.error == EmailCodeError.Incorrect && digits.isEmpty() -> "Неверный код. Введите его ещё раз."
            state.error == EmailCodeError.RateLimited -> "Слишком много попыток. Попробуйте позже."
            state.error == EmailCodeError.Network -> "Нет связи. Проверьте подключение и повторите ввод."
            state.error == EmailCodeError.InvalidResponse -> "Не удалось проверить ответ сервера. Запросите новый код."
            else -> null
        }
        message?.let { Text(it, color = colors.danger, style = type.body) }
        val wait = state.retrySeconds
        val retry = if (wait > 0) "Отправить снова через ${wait / 60}:${(wait % 60).toString().padStart(2, '0')}" else "Отправить новый код"
        Text(
            text = retry,
            color = if (wait == 0) colors.accent else colors.textMuted,
            style = type.meta,
            modifier = Modifier.clickable(enabled = wait == 0 && !busy, role = Role.Button) {
                if (wait == 0 && !busy) {
                    digits = ""
                    request()
                }
            },
        )
        if (!state.expired) {
            Text(
                text = if (busy) "Проверяем…" else "Войти",
                color = if (ready) colors.onAccent else colors.textMuted,
                style = type.bodyStrong,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().background(if (ready) colors.accent else colors.bgBase, AssisterTheme.shapes.control)
                    .clickable(enabled = ready, role = Role.Button, onClick = ::submit).padding(AssisterSpacing.m),
            )
        }
        Text("Вернуться ко входу", Modifier.clickable(enabled = !busy, role = Role.Button, onClick = cancel), color = colors.accent, style = type.body)
    }
}

@Composable
private fun CodeInput(digits: String, enabled: Boolean, change: (String) -> Unit, submit: () -> Unit) {
    val colors = AssisterTheme.colors
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (enabled) focus.requestFocus() }
    BasicTextField(
        value = digits,
        onValueChange = { input ->
            val value = input.filterNot { it.isWhitespace() || it == '-' }
            if (value.length <= EmailCodeState.DIGITS && value.all { it in '0'..'9' }) change(value)
        },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = "Код подтверждения" }
            .onPreviewKeyEvent {
                if (it.key != Key.Enter && it.key != Key.NumPadEnter) return@onPreviewKeyEvent false
                if (it.type == KeyEventType.KeyDown) submit()
                true
            },
        decorationBox = { input ->
            Box {
                Box(Modifier.matchParentSize().alpha(0f)) { input() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    repeat(EmailCodeState.DIGITS) { index ->
                        val active = focused && index == digits.length.coerceAtMost(EmailCodeState.DIGITS - 1)
                        val border = if (active) colors.accent else colors.borderStrong
                        val cell = Modifier.weight(1f).height(AssisterSizes.Desktop.emailCodeCell)
                            .background(colors.bgBase, AssisterTheme.shapes.control)
                            .border(AssisterSizes.Stroke.hairline, border, AssisterTheme.shapes.control)
                        Box(cell, contentAlignment = Alignment.Center) {
                            Text(digits.getOrNull(index)?.toString().orEmpty(), style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                        }
                    }
                }
            }
        },
    )
}

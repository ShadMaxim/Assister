package app.assister.android

import app.assister.core.auth.RecoveryAction
import app.assister.core.auth.AccountStatus
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import app.assister.settings.ui.account.PasswordSignIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.datetime.TimeZone

@Composable
internal fun AndroidWelcomeScreen(onContinue: (TimeZone) -> Unit, error: String?, busy: Boolean, modifier: Modifier = Modifier,
    onSignIn: (String, String) -> Unit = { _, _ -> },
    signInError: String? = null,
    onRegister: (String, String) -> Unit = { _, _ -> },
    confirmationEmail: String? = null,
    recovery: AccountStatus.Recovery? = null,
    onRecover: (RecoveryAction) -> Unit = {},
    emailCode: app.assister.core.auth.EmailCodeState? = null,
    onRequestCode: (String) -> Unit = {},
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var local by remember { mutableStateOf(true) }
    var zoneText by remember { mutableStateOf(TimeZone.currentSystemDefault().id) }
    var validationError by remember { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxSize().background(colors.bgBase).verticalScroll(rememberScrollState()).padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.xxl)) {
        Text("Ritm", style = type.screenTitle, color = colors.textPrimary)
        Spacer(Modifier.height(AssisterSpacing.s))
        Text("Неделя, которая закрывается сама", style = type.heroTitle, color = colors.textPrimary)
        Spacer(Modifier.height(AssisterSpacing.s))
        Text("В понедельник в 00:00 выполненное уходит в архив, а открытое переезжает на новую неделю.", style = type.body, color = colors.textSecondary)
        Spacer(Modifier.height(AssisterSpacing.xl))
        Text("КАК НАЧАТЬ", style = type.meta, color = colors.textSecondary)
        WelcomeChoice("Начать без аккаунта", "Данные останутся только на этом устройстве. Аккаунт можно подключить позже.", local, enabled = !busy) { local = true }
        WelcomeChoice("Войти по email", "Вход по паролю или создание аккаунта.", !local, enabled = !busy) { local = false }
        Spacer(Modifier.height(AssisterSpacing.l))
        if (local) {
            Text("Часовой пояс", style = type.bodyStrong, color = colors.textPrimary)
            OutlinedTextField(zoneText, { zoneText = it }, enabled = !busy, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), label = { Text("Пояс устройства") }, modifier = Modifier.fillMaxWidth())
            Text("Неделя закрывается в пн 00:00 по этому поясу. Поездки не сдвигают границу.", style = type.caption, color = colors.textSecondary)
            (error ?: validationError)?.let { Text(it, style = type.caption, color = colors.danger) }
            Text("Продолжить", Modifier.align(Alignment.End).heightIn(min = AssisterSizes.Android.touchTarget)
                .background(if (!busy) colors.accent else colors.controlOff, AssisterTheme.shapes.control)
                .clickable(enabled = !busy, role = Role.Button) {
                    runCatching { TimeZone.of(zoneText) }.onSuccess { validationError = null; onContinue(it) }
                        .onFailure { validationError = "Укажите часовой пояс в формате Europe/Minsk" }
                }.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.m),
                style = type.bodyStrong, color = colors.onAccent)
        } else {
            PasswordSignIn(busy, onSignIn, onRegister, confirmationEmail, recovery, onRecover, emailCode, onRequestCode)
            signInError?.let { Text(it, style = type.caption, color = colors.danger) }
        }
    }
}

@Preview(name = "Android welcome", widthDp = 412, heightDp = 915)
@Composable
private fun AndroidWelcomePreview() {
    AssisterMobilePreview { AndroidWelcomeScreen({}, null, false, Modifier.fillMaxSize()) }
}

@Preview(name = "Android welcome error", widthDp = 412, heightDp = 915)
@Composable
private fun AndroidWelcomeErrorPreview() {
    AssisterMobilePreview { AndroidWelcomeScreen({}, "Не удалось сохранить профиль", false, Modifier.fillMaxSize()) }
}

@Preview(name = "Android welcome busy", widthDp = 412, heightDp = 915)
@Composable
private fun AndroidWelcomeBusyPreview() {
    AssisterMobilePreview { AndroidWelcomeScreen({}, null, true, Modifier.fillMaxSize()) }
}

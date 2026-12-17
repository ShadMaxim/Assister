package app.assister.desktop

import app.assister.core.auth.RecoveryAction
import app.assister.core.auth.AccountStatus
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import app.assister.settings.ui.account.PasswordSignIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.assister.core.ui.theme.*
import kotlinx.datetime.TimeZone
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.preview.AssisterPreview

@Composable internal fun WelcomeScreen(onContinue: (TimeZone) -> Unit, error: String?, busy: Boolean, modifier: Modifier = Modifier,
    onSignIn: (String, String) -> Unit = { _, _ -> },
    signInError: String? = null,
    onRegister: (String, String) -> Unit = { _, _ -> },
    confirmationEmail: String? = null,
    recovery: AccountStatus.Recovery? = null,
    onRecover: (RecoveryAction) -> Unit = {},
    google: app.assister.core.auth.GoogleLogin? = null,
    onGoogle: (Boolean) -> Unit = {},
    emailCode: app.assister.core.auth.EmailCodeState? = null,
    onRequestCode: (String) -> Unit = {},
    onVerifyCode: (String, String) -> Unit = { _, _ -> },
) {
    val colors = AssisterTheme.colors; val type = AssisterTheme.typography
    var local by remember { mutableStateOf(true) }; var zoneText by remember { mutableStateOf(TimeZone.currentSystemDefault().id) }
    var validationError by remember { mutableStateOf<String?>(null) }
    Row(modifier.fillMaxSize().background(colors.bgBase)) {
        Column(Modifier.fillMaxHeight().width(AssisterSizes.Desktop.welcomeSidebar).background(colors.surfaceSidebar).padding(AssisterSpacing.xxl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xxl)) {
            Text(APP_NAME, style = type.screenTitle, color = colors.textPrimary)
            Text("Неделя, которая закрывается сама", style = type.heroTitle, color = colors.textPrimary)
            Text("В понедельник в 00:00 выполненное уходит в архив, а открытое переезжает на новую неделю.", style = type.body, color = colors.textSecondary)
            Text(AssisterTheme.shortcuts.let { "${it.search}  поиск и команды\n${it.voice}  голосовая команда\n${it.quickAdd}  быстро добавить" }, style = type.meta, color = colors.textSecondary)
        }
        Column(Modifier.fillMaxHeight().weight(1f).verticalScroll(rememberScrollState()).padding(AssisterSpacing.xxl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l)) {
            Text("КАК НАЧАТЬ", style = type.meta, color = colors.textSecondary)
            WelcomeChoice("Начать без аккаунта", "Данные останутся только на этом устройстве. Аккаунт можно подключить позже.", local, enabled = !busy) { local = true }
            WelcomeChoice("Войти по email", "Вход по паролю или создание аккаунта.", !local, enabled = !busy) { local = false }
            google?.let { app.assister.settings.ui.account.GoogleAction(it, busy, onGoogle) }
            if (local) {
                Text("Часовой пояс", style = type.bodyStrong, color = colors.textPrimary)
                androidx.compose.material3.OutlinedTextField(zoneText, { zoneText = it }, enabled = local && !busy, singleLine = true, label = { Text("Пояс устройства") })
                Text("Неделя закрывается в пн 00:00 по этому поясу. Поездки не сдвигают границу.", style = type.caption, color = colors.textSecondary)
                (error ?: validationError)?.let { Text(it, style = type.caption, color = colors.danger) }
                Text("Продолжить ↵", Modifier.align(Alignment.End).background(if (local && !busy) colors.accent else colors.controlOff, AssisterTheme.shapes.control).clickable(enabled = local && !busy, role = Role.Button) { runCatching { TimeZone.of(zoneText) }.onSuccess { validationError = null; onContinue(it) }.onFailure { validationError = "Укажите часовой пояс в формате Europe/Minsk" } }.semantics { contentDescription = "Продолжить" }.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.m), style = type.bodyStrong, color = colors.onAccent)
            } else {
                PasswordSignIn(busy, onSignIn, onRegister, confirmationEmail, recovery, onRecover, emailCode, onRequestCode, onVerifyCode)
                signInError?.let { Text(it, style = type.caption, color = colors.danger) }
            }
        }
    }
}

@Composable
@Preview(name = "Приветствие", widthDp = 1100, heightDp = 720)
private fun WelcomeScreen_DefaultPreview() {
    AssisterPreview(padding = 0.dp) { WelcomeScreen({}, null, false) }
}

@Composable
@Preview(name = "Сохранение", widthDp = 1100, heightDp = 720)
private fun WelcomeScreen_BusyPreview() {
    AssisterPreview(padding = 0.dp) { WelcomeScreen({}, null, true) }
}

@Composable
@Preview(name = "Ошибка", widthDp = 1100, heightDp = 720)
private fun WelcomeScreen_ErrorPreview() {
    AssisterPreview(padding = 0.dp) { WelcomeScreen({}, "Не удалось сохранить профиль", false) }
}

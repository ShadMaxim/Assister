package app.assister.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.dp
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.datetime.TimeZone

@Composable
internal fun AndroidWelcomeScreen(onContinue: (TimeZone) -> Unit, error: String?, busy: Boolean, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var local by remember { mutableStateOf(true) }
    var zoneText by remember { mutableStateOf(TimeZone.currentSystemDefault().id) }
    var validationError by remember { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxSize().background(colors.bgBase).padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.xxl)) {
        Text("Assister", style = type.screenTitle, color = colors.textPrimary)
        Spacer(Modifier.height(AssisterSpacing.s))
        Text("Неделя, которая закрывается сама", style = type.heroTitle, color = colors.textPrimary)
        Spacer(Modifier.height(AssisterSpacing.s))
        Text("В понедельник в 00:00 выполненное уходит в архив, а открытое переезжает на новую неделю.", style = type.body, color = colors.textSecondary)
        Spacer(Modifier.height(AssisterSpacing.xl))
        Text("КАК НАЧАТЬ", style = type.meta, color = colors.textSecondary)
        WelcomeChoice("Начать без аккаунта", "Данные останутся только на этом устройстве. Аккаунт можно подключить позже.", local, enabled = !busy) { local = true }
        WelcomeChoice("Войти по email", "Синхронизация появится вместе с аккаунтами.", !local, enabled = false) { local = false }
        Spacer(Modifier.height(AssisterSpacing.l))
        Text("Часовой пояс", style = type.bodyStrong, color = colors.textPrimary)
        OutlinedTextField(zoneText, { zoneText = it }, enabled = local && !busy, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), label = { Text("Пояс устройства") }, modifier = Modifier.fillMaxWidth())
        Text("Неделя закрывается в пн 00:00 по этому поясу. Поездки не сдвигают границу.", style = type.caption, color = colors.textSecondary)
        if (!local) Text("Вход будет доступен с задачами аккаунтов.", style = type.caption, color = colors.warning)
        (error ?: validationError)?.let { Text(it, style = type.caption, color = colors.danger) }
        Spacer(Modifier.weight(1f))
        Text("Продолжить", Modifier.align(Alignment.End).heightIn(min = AssisterSizes.Android.touchTarget).background(if (local && !busy) colors.accent else colors.controlOff, AssisterTheme.shapes.control).clickable(enabled = local && !busy, role = Role.Button) {
            runCatching { TimeZone.of(zoneText) }.onSuccess { validationError = null; onContinue(it) }.onFailure { validationError = "Укажите часовой пояс в формате Europe/Minsk" }
        }.semantics { contentDescription = "Продолжить" }.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.m).wrapContentHeight(Alignment.CenterVertically), style = type.bodyStrong, color = if (local && !busy) colors.onAccent else colors.textMuted)
    }
}

@Composable
private fun WelcomeChoice(title: String, subtitle: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(Modifier.fillMaxWidth().padding(vertical = AssisterSpacing.xs).border(AssisterSizes.Stroke.hairline, if (selected) colors.accent else colors.borderDefault, AssisterTheme.shapes.card).clickable(enabled = enabled, onClick = onClick).padding(AssisterSpacing.l)) {
        Text(title, style = type.bodyStrong, color = if (enabled) colors.textPrimary else colors.textMuted)
        Text(subtitle, style = type.caption, color = colors.textSecondary)
    }
}

@Preview(name = "Android welcome", widthDp = 412, heightDp = 915)
@Composable
private fun AndroidWelcomePreview() {
    AssisterPreview(padding = 0.dp) { AndroidWelcomeScreen({}, null, false, Modifier.fillMaxSize()) }
}

@Preview(name = "Android welcome error", widthDp = 412, heightDp = 915)
@Composable
private fun AndroidWelcomeErrorPreview() {
    AssisterPreview(padding = 0.dp) { AndroidWelcomeScreen({}, "Не удалось сохранить профиль", false, Modifier.fillMaxSize()) }
}

@Preview(name = "Android welcome busy", widthDp = 412, heightDp = 915)
@Composable
private fun AndroidWelcomeBusyPreview() {
    AssisterPreview(padding = 0.dp) { AndroidWelcomeScreen({}, null, true, Modifier.fillMaxSize()) }
}

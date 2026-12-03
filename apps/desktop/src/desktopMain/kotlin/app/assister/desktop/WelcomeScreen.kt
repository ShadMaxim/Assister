package app.assister.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

@Composable internal fun WelcomeScreen(onContinue: (TimeZone) -> Unit, error: String?, busy: Boolean, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors; val type = AssisterTheme.typography
    var local by remember { mutableStateOf(true) }; var zoneText by remember { mutableStateOf(TimeZone.currentSystemDefault().id) }
    var validationError by remember { mutableStateOf<String?>(null) }
    Row(modifier.fillMaxSize().background(colors.bgBase)) {
        Column(Modifier.fillMaxHeight().width(AssisterSizes.Desktop.welcomeSidebar).background(colors.surfaceSidebar).padding(AssisterSpacing.xxl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xxl)) {
            Text("Assister", style = type.screenTitle, color = colors.textPrimary)
            Text("Неделя, которая закрывается сама", style = type.heroTitle, color = colors.textPrimary)
            Text("В понедельник в 00:00 выполненное уходит в архив, а открытое переезжает на новую неделю.", style = type.body, color = colors.textSecondary)
            Text(if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) "Ctrl+K  поиск и команды\nAlt+Space  голосовая команда\nWin+Alt+N  быстро добавить" else "⌘K  поиск и команды\n⌥Space  голосовая команда\n⌥⌘N  быстро добавить", style = type.meta, color = colors.textSecondary)
        }
        Column(Modifier.fillMaxHeight().weight(1f).padding(AssisterSpacing.xxl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l)) {
            Text("КАК НАЧАТЬ", style = type.meta, color = colors.textSecondary)
            WelcomeChoice("Начать без аккаунта", "Данные останутся только на этом устройстве. Аккаунт можно подключить позже.", local) { local = true }
            WelcomeChoice("Войти по email", "Синхронизация появится вместе с аккаунтами.", !local) { local = false }
            Text("Часовой пояс", style = type.bodyStrong, color = colors.textPrimary)
            androidx.compose.material3.OutlinedTextField(zoneText, { zoneText = it }, enabled = local && !busy, singleLine = true, label = { Text("Пояс устройства") })
            Text("Неделя закрывается в пн 00:00 по этому поясу. Поездки не сдвигают границу.", style = type.caption, color = colors.textSecondary)
            if (!local) Text("Вход будет доступен с задачами аккаунтов.", style = type.caption, color = colors.warning)
            (error ?: validationError)?.let { Text(it, style = type.caption, color = colors.danger) }
            Spacer(Modifier.weight(1f))
            Text("Продолжить ↵", Modifier.align(Alignment.End).background(if (local && !busy) colors.accent else colors.controlOff, AssisterTheme.shapes.control).clickable(enabled = local && !busy, role = Role.Button) { runCatching { TimeZone.of(zoneText) }.onSuccess { validationError = null; onContinue(it) }.onFailure { validationError = "Укажите часовой пояс в формате Europe/Minsk" } }.semantics { contentDescription = "Продолжить" }.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.m), style = type.bodyStrong, color = colors.onAccent)
        }
    }
}

@Composable private fun WelcomeChoice(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val c = AssisterTheme.colors; val t = AssisterTheme.typography
    Column(Modifier.fillMaxWidth().border(AssisterSizes.Stroke.hairline, if (selected) c.accent else c.borderDefault, AssisterTheme.shapes.card).clickable(onClick = onClick).padding(AssisterSpacing.l)) { Text(title, style = t.bodyStrong, color = c.textPrimary); Text(subtitle, style = t.caption, color = c.textSecondary) }
}

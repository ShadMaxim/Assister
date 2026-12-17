package app.assister.settings.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.core.auth.GoogleLogin
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
fun GoogleAction(state: GoogleLogin, busy: Boolean, action: (Boolean) -> Unit) {
    val waiting = state == GoogleLogin.Waiting
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val message = when (state) {
        GoogleLogin.Ready -> "Тестовый вход без подключения к Google."
        GoogleLogin.Waiting -> "Подтвердите тестовый вход в браузере."
        GoogleLogin.Cancelled -> "Вход отменён."
        GoogleLogin.Failed -> "Не удалось войти. Попробуйте ещё раз."
        GoogleLogin.TimedOut -> "Время ожидания истекло. Начните вход заново."
    }
    val button = Modifier.clickable(enabled = waiting || !busy, role = Role.Button) { action(waiting) }
        .padding(vertical = AssisterSpacing.m)
    Text(if (waiting) "Отменить вход" else "Войти через Google", button, color = colors.accent, style = type.bodyStrong)
    Text(message, color = colors.textSecondary, style = type.caption)
}

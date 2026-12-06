package app.assister.android

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun WelcomeChoice(title: String, subtitle: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(Modifier.fillMaxWidth().padding(vertical = AssisterSpacing.xs).border(AssisterSizes.Stroke.hairline, if (selected) colors.accent else colors.borderDefault, AssisterTheme.shapes.card).clickable(enabled = enabled, onClick = onClick).padding(AssisterSpacing.l)) {
        Text(title, style = type.bodyStrong, color = if (enabled) colors.textPrimary else colors.textMuted)
        Text(subtitle, style = type.caption, color = colors.textSecondary)
    }
}

@Composable
@Preview(name = "Выбран, не выбран, недоступен", widthDp = 412)
private fun WelcomeChoice_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.xl) {
        Column {
            WelcomeChoice("Начать без аккаунта", "Данные останутся только на этом устройстве.", selected = true, enabled = true) {}
            WelcomeChoice("Войти по email", "Синхронизация через одноразовый код.", selected = false, enabled = true) {}
            WelcomeChoice("Войти по email", "Синхронизация через одноразовый код.", selected = false, enabled = false) {}
        }
    }
}

package app.assister.desktop

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview

@Composable internal fun WelcomeChoice(title: String, subtitle: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val c = AssisterTheme.colors; val t = AssisterTheme.typography
    Column(Modifier.fillMaxWidth().border(AssisterSizes.Stroke.hairline, if (selected) c.accent else c.borderDefault, AssisterTheme.shapes.card).clickable(enabled = enabled, onClick = onClick).padding(AssisterSpacing.l)) { Text(title, style = t.bodyStrong, color = c.textPrimary); Text(subtitle, style = t.caption, color = c.textSecondary) }
}

@Composable
@Preview(name = "Выбран и не выбран", widthDp = 600)
private fun WelcomeChoice_Preview() {
    AssisterPreview {
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(AssisterSpacing.l)) {
            WelcomeChoice("Начать без аккаунта", "Данные останутся только на этом устройстве.", selected = true) {}
            WelcomeChoice("Войти по email", "Для существующего аккаунта по паролю.", selected = false) {}
        }
    }
}

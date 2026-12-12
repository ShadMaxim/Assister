package app.assister.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes

@Composable internal fun MenuItem(label: String, key: String, action: (() -> Unit)?) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Row(Modifier.fillMaxWidth().height(32.dp).clickable(enabled = action != null) { action?.invoke() }.padding(horizontal = AssisterSpacing.m), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
        Text(label, Modifier.weight(1f), style = type.body, color = if (action == null) colors.textMuted else colors.textPrimary)
        Text(key, style = type.meta, color = colors.textSecondary)
    }
}

@Composable
@Preview(name = "Активный и неактивный")
private fun MenuItem_Preview() {
    AssisterPreview {
        Column(Modifier.width(AssisterSizes.Desktop.menuBarWidth)) {
            MenuItem("Открыть $APP_NAME", "⌘O") {}
            MenuItem("Подготовить релиз Compose", "04.12", null)
        }
    }
}

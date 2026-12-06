package app.assister.settings.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable internal fun ToggleRow(title: String, checked: Boolean, detail: String, enabled: Boolean, onChange: (Boolean) -> Unit) { Column(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }.padding(vertical = AssisterSpacing.s)) { Text(title, style = AssisterTheme.typography.bodyStrong, color = AssisterTheme.colors.textPrimary); Text(if (checked) "Включено · $detail" else "Выключено · $detail", style = AssisterTheme.typography.caption, color = AssisterTheme.colors.textSecondary) } }

@Composable
@Preview(name = "Включено, выключено, недоступно", widthDp = 412)
private fun ToggleRow_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.xl) {
        Column {
            ToggleRow("Скрывать выполненные", true, "Они остаются в колонке до закрытия недели.", true) {}
            ToggleRow("Скрывать выполненные", false, "Они остаются в колонке до закрытия недели.", true) {}
            ToggleRow("Подсказывать названия", false, "Распознавание недоступно.", false) {}
        }
    }
}

package app.assister.settings.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.core.ui.theme.AssisterSpacing

@Composable internal fun SettingRow(title: String, value: String, enabled: Boolean, onClick: () -> Unit) { Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.listRow).clickable(enabled = enabled, role = Role.Button, onClick = onClick), horizontalArrangement = Arrangement.SpaceBetween) { Text(title, style = AssisterTheme.typography.bodyStrong, color = AssisterTheme.colors.textPrimary); Text(value, style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textSecondary) } }

@Composable
@Preview(name = "Доступна и недоступна", widthDp = 412)
private fun SettingRow_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.xl) {
        Column {
            SettingRow("Часовой пояс", "Europe/Minsk", enabled = true) {}
            SettingRow("Часовой пояс", "Europe/Moscow · запланирован", enabled = false) {}
        }
    }
}

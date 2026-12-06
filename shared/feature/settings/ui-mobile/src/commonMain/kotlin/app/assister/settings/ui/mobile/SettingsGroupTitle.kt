package app.assister.settings.ui.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable internal fun SettingsGroupTitle(text: String) { Text(text, style = AssisterTheme.typography.label, color = AssisterTheme.colors.textMuted, modifier = Modifier.padding(top = AssisterSpacing.s)) }

@Composable
@Preview(name = "Заголовок группы", widthDp = 412)
private fun SettingsGroupTitle_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.xl) { SettingsGroupTitle("ВРЕМЯ") }
}

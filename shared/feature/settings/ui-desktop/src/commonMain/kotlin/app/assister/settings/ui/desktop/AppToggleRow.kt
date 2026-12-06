package app.assister.settings.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun AppToggleRow(title: String, checked: Boolean, detail: String, onChange: (Boolean) -> Unit, colors: app.assister.core.ui.theme.AssisterColors, type: app.assister.core.ui.theme.AssisterTypography) {
    Row(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) { Text(title, style = type.bodyStrong, color = colors.textPrimary); Text(detail, style = type.caption, color = colors.textMuted) }
        Box(Modifier.width(AssisterSizes.Desktop.projectSwitchWidth).height(AssisterSizes.Desktop.projectSwitchHeight).semantics { contentDescription = title }.toggleable(checked, role = Role.Switch, onValueChange = onChange).background(if (checked) colors.accent else colors.controlOff, CircleShape).padding(AssisterSizes.Stroke.progress)) { Box(Modifier.size(AssisterSizes.Desktop.projectSwitchThumb).align(if (checked) Alignment.CenterEnd else Alignment.CenterStart).background(colors.textSecondary, CircleShape)) }
    }
}

@Composable
@Preview(name = "Включено и выключено", widthDp = 720)
private fun AppToggleRow_Preview() {
    AssisterPreview {
        Column {
            AppToggleRow("Фоновый режим", true, "Окно скрывается, значок остаётся в строке меню.", {}, AssisterTheme.colors, AssisterTheme.typography)
            AppToggleRow("Запускать при входе", false, "Требуется разрешение", {}, AssisterTheme.colors, AssisterTheme.typography)
        }
    }
}

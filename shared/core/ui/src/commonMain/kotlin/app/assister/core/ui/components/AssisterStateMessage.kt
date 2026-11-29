package app.assister.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

/** Общая подпись для загрузки, пустого состояния и ошибки с повтором. */
@Composable
fun AssisterStateMessage(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val colors = AssisterTheme.colors
    Column(modifier.padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
        Text(message, style = AssisterTheme.typography.body, color = colors.textMuted)
        if (onRetry != null) {
            Text("Повторить", Modifier.background(colors.surfaceRaised, AssisterTheme.shapes.control)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control)
                .clickable(role = Role.Button, onClick = onRetry).padding(horizontal = AssisterSpacing.l, vertical = AssisterSpacing.s),
                style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
        }
    }
}

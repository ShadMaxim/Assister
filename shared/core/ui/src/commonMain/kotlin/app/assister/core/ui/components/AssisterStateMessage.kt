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
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object AssisterStateMessageDimens {
    val spacingXl = AssisterSpacing.xl
    val spacingS = AssisterSpacing.s
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingL = AssisterSpacing.l
}

/** Общая подпись для загрузки, пустого состояния и ошибки с повтором. */
@Composable
fun AssisterStateMessage(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val colors = AssisterTheme.colors
    Column(modifier.padding(AssisterStateMessageDimens.spacingXl), verticalArrangement = Arrangement.spacedBy(AssisterStateMessageDimens.spacingS)) {
        Text(message, style = AssisterTheme.typography.body, color = colors.textMuted)
        if (onRetry != null) {
            Text(
                text = "Повторить",
                modifier = Modifier.background(colors.surfaceRaised, AssisterTheme.shapes.control)
                    .border(AssisterStateMessageDimens.hairlineStroke, colors.borderStrong, AssisterTheme.shapes.control)
                    .clickable(role = Role.Button, onClick = onRetry).padding(horizontal = AssisterStateMessageDimens.spacingL, vertical = AssisterStateMessageDimens.spacingS),
                style = AssisterTheme.typography.bodyStrong,
                color = colors.textPrimary,
            )
        }
    }
}

@Composable
@Preview(name = "Загрузка", widthDp = 300)
private fun AssisterStateMessage_LoadingPreview() {
    AssisterPreview {
        AssisterStateMessage("Загрузка проектов…")
    }
}

@Composable
@Preview(name = "Ошибка с повтором", widthDp = 300)
private fun AssisterStateMessage_ErrorPreview() {
    AssisterPreview {
        AssisterStateMessage("Не удалось загрузить проекты", onRetry = {})
    }
}

@Composable
@Preview(name = "Пустое состояние", widthDp = 300)
private fun AssisterStateMessage_EmptyPreview() {
    AssisterPreview {
        AssisterStateMessage("Нет карточек")
    }
}

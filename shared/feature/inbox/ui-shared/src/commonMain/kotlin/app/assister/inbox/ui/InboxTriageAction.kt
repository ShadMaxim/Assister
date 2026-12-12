package app.assister.inbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object InboxTriageActionDimens {
    val inboxAction = AssisterSizes.Desktop.inboxAction
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingS = AssisterSpacing.s
    val spacingXxs = AssisterSpacing.xxs
}

@Composable
fun InboxTriageAction(text: String, enabled: Boolean, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.control
    val background = when {
        primary && enabled -> colors.accent
        primary -> colors.surfaceMuted
        else -> colors.surfaceSidebar
    }
    val foreground = when {
        !enabled -> colors.textMuted
        primary -> colors.onAccent
        else -> colors.textPrimary
    }
    Box(
        modifier = modifier.heightIn(min = InboxTriageActionDimens.inboxAction)
            .background(background, shape)
            .border(InboxTriageActionDimens.hairlineStroke, if (primary && enabled) colors.accent else colors.borderStrong, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = InboxTriageActionDimens.spacingS, vertical = InboxTriageActionDimens.spacingXxs),
        contentAlignment = Alignment.Center,
        content = {
            Text(text, style = AssisterTheme.typography.bodyStrong, color = foreground)
        },
    )
}

@Composable
@Preview(name = "Основное действие", widthDp = 220)
private fun InboxTriageAction_PrimaryPreview() {
    AssisterPreview {
        InboxTriageAction("Перенести", enabled = true, primary = true, modifier = Modifier, onClick = {})
    }
}

@Composable
@Preview(name = "Дополнительное действие", widthDp = 220)
private fun InboxTriageAction_SecondaryPreview() {
    AssisterPreview {
        InboxTriageAction("Перенести", enabled = true, primary = false, modifier = Modifier, onClick = {})
    }
}

@Composable
@Preview(name = "Недоступное действие", widthDp = 220)
private fun InboxTriageAction_DisabledPreview() {
    AssisterPreview {
        InboxTriageAction("Перенести", enabled = false, primary = true, modifier = Modifier, onClick = {})
    }
}

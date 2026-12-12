package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object ProjectGroupLabelDimens {
    val spacingS = AssisterSpacing.s
    val spacingXs = AssisterSpacing.xs
}

@Composable
internal fun ProjectGroupLabel(title: String) {
    Text(
        text = title,
        style = AssisterTheme.typography.label,
        color = AssisterTheme.colors.textMuted,
        modifier = Modifier.padding(start = ProjectGroupLabelDimens.spacingS, top = ProjectGroupLabelDimens.spacingXs, bottom = ProjectGroupLabelDimens.spacingXs),
    )
}

@Composable
@Preview(name = "Группа проектов", widthDp = 220)
private fun ProjectGroupLabel_DefaultPreview() {
    AssisterPreview {
        ProjectGroupLabel("ЗАКРЕПЛЁННЫЕ")
    }
}

package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterRadius
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.ui.preview.previewSearch

private object SearchArchiveHintDimens {
    val spacingS = AssisterSpacing.s
    val control = AssisterRadius.control
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXs = AssisterSpacing.xs
    val spacingXxs = AssisterSpacing.xxs
    val spacingToast = AssisterSpacing.toast
    val spacingM = AssisterSpacing.m
}

@Composable
internal fun SearchArchiveHint(text: String) {
    val color = AssisterTheme.colors.borderDefault
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = SearchArchiveHintDimens.spacingS).drawBehind {
            drawRoundRect(
                color = color,
                cornerRadius = CornerRadius(SearchArchiveHintDimens.control.toPx()),
                style = Stroke(SearchArchiveHintDimens.hairlineStroke.toPx(), pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(SearchArchiveHintDimens.spacingXs.toPx(), SearchArchiveHintDimens.spacingXxs.toPx()),
                )),
            )
        }.padding(horizontal = SearchArchiveHintDimens.spacingToast, vertical = SearchArchiveHintDimens.spacingM),
        style = AssisterTheme.typography.caption,
        color = AssisterTheme.colors.textMuted,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
@Preview(name = "Совпадения в архиве", widthDp = 685)
private fun SearchArchiveHint_DefaultPreview() {
    AssisterPreview {
        SearchArchiveHint(requireNotNull(previewSearch.archiveHint))
    }
}

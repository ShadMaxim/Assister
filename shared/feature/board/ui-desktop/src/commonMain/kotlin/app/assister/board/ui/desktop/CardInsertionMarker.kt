package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme

private object CardInsertionMarkerDimens {
    val progressStroke = AssisterSizes.Stroke.progress
}

@Composable
internal fun CardInsertionMarker() {
    Box(Modifier.fillMaxWidth().height(CardInsertionMarkerDimens.progressStroke).background(AssisterTheme.colors.accent)
        .semantics { contentDescription = "Место вставки карточки" })
}

@Composable
@Preview(name = "Место вставки", widthDp = 270)
private fun CardInsertionMarker_DefaultPreview() {
    AssisterPreview {
        CardInsertionMarker()
    }
}

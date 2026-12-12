package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object SearchSectionTitleDimens {
    val spacingS = AssisterSpacing.s
    val spacingXs = AssisterSpacing.xs
}

@Composable
internal fun SearchSectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = SearchSectionTitleDimens.spacingS, vertical = SearchSectionTitleDimens.spacingXs),
        style = AssisterTheme.typography.label,
        color = AssisterTheme.colors.textMuted,
    )
}

@Composable
@Preview(name = "Заголовок группы", widthDp = 300)
private fun SearchSectionTitle_DefaultPreview() {
    AssisterPreview {
        SearchSectionTitle("КАРТОЧКИ · 2")
    }
}

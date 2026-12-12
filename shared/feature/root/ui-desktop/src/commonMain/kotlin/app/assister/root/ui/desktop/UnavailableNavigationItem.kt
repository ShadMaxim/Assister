package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object UnavailableNavigationItemDimens {
    val navItem = AssisterSizes.Desktop.navItem
    val spacingS = AssisterSpacing.s
}

@Composable
internal fun UnavailableNavigationItem(title: String) {
    Box(
        modifier = Modifier.fillMaxWidth().height(UnavailableNavigationItemDimens.navItem)
            .semantics { disabled() }.padding(horizontal = UnavailableNavigationItemDimens.spacingS),
        contentAlignment = Alignment.CenterStart,
        content = {
            Text(title, style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
        },
    )
}

@Composable
@Preview(name = "Недоступный раздел", widthDp = 220)
private fun UnavailableNavigationItem_DefaultPreview() {
    AssisterPreview {
        UnavailableNavigationItem("Настройки")
    }
}

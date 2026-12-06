package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun ProjectAction(title: String, onClick: () -> Unit, suffix: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).clickable(onClick = onClick).padding(AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = AssisterTheme.typography.body, color = AssisterTheme.colors.textPrimary)
        suffix?.let { Text(it, style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textSecondary) }
    }
}

@Composable
@Preview(name = "С числом и без", widthDp = 412)
private fun ProjectAction_Preview() {
    AssisterMobilePreview {
        Column {
            ProjectAction("Архив проектов", {}, "2")
            ProjectAction("Настройки", {})
        }
    }
}

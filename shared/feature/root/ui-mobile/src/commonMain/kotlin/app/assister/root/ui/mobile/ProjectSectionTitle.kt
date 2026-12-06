package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun ProjectSectionTitle(title: String) {
    Text(title, Modifier.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.columnInset), style = AssisterTheme.typography.label, color = AssisterTheme.colors.textSecondary)
}

@Composable
@Preview(name = "Заголовок раздела", widthDp = 412)
private fun ProjectSectionTitle_Preview() {
    AssisterMobilePreview { ProjectSectionTitle("ЗАКРЕПЛЁННЫЕ") }
}

package app.assister.board.ui.mobile

import app.assister.board.ui.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.assister.board.api.*
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun BoardHeaderButton(description: String, text: String, onClick: () -> Unit) {
    Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = description }.clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, style = AssisterTheme.typography.screenTitle, color = AssisterTheme.colors.textPrimary)
    }
}

@Composable
@Preview(name = "Кнопки заголовка")
private fun BoardHeaderButtonPreview() {
    AssisterMobilePreview {
        Row {
            BoardHeaderButton("Поиск", "⌕") {}
            BoardHeaderButton("Быстро добавить", "+") {}
        }
    }
}

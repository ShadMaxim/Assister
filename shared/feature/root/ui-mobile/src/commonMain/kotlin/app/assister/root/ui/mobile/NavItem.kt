package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun NavItem(
    icon: Int,
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    count: Int = 0
) {
    Column(
        modifier = modifier.height(AssisterSizes.Android.micButton)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = {
            val color =
                if (selected) AssisterTheme.colors.accent else AssisterTheme.colors.textSecondary
            Box {
                NavIcon(
                    icon = icon,
                    color = color
                )
                if (count > 0) {
                    Text(
                        text = count.toString(),
                        modifier = Modifier.align(Alignment.TopEnd)
                            .offset(x = AssisterSpacing.m, y = -AssisterSpacing.xs)
                            .background(AssisterTheme.colors.danger, CircleShape)
                            .padding(horizontal = AssisterSpacing.xs),
                        color = AssisterTheme.colors.bgBase,
                        style = AssisterTheme.typography.meta,
                    )
                }
            }
            Spacer(modifier = Modifier.height(AssisterSpacing.xs))
            Text(
                text = label,
                color = color,
                style = AssisterTheme.typography.caption.copy(
                    fontWeight = if (selected) FontWeight.SemiBold
                    else FontWeight.Normal
                ),
                maxLines = 1
            )
        },
    )
}

@Composable
@Preview(name = "Выбран, не выбран, со счётчиком", widthDp = 412)
private fun NavItem_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        Row {
            NavItem(0, "Моя неделя", true, Modifier.weight(1f), {})
            NavItem(1, "Проекты", false, Modifier.weight(1f), {})
            NavItem(2, "Входящие", false, Modifier.weight(1f), {}, count = 12)
        }
    }
}

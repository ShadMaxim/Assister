package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun DroidNav(
    selected: DroidTab?,
    count: Int,
    recording: Boolean,
    onTab: (DroidTab) -> Unit,
    onVoice: () -> Unit
) {
    val colors = AssisterTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(AssisterSizes.Android.bottomNav)
            .background(colors.surfaceSidebar)
            .drawBehind {
                drawLine(
                    color = colors.borderDefault,
                    start = Offset.Zero,
                    end = Offset(size.width, 0f),
                    strokeWidth = AssisterSizes.Stroke.hairline.toPx(),
                )
            },
        verticalAlignment = Alignment.CenterVertically,
        content = {
            NavItem(
                icon = 0,
                label = "Моя неделя",
                selected = selected == DroidTab.Week,
                modifier = Modifier.weight(1f),
                onClick = { onTab(DroidTab.Week) },
            )
            NavItem(
                icon = 1,
                label = "Проекты",
                selected = selected == DroidTab.Projects,
                modifier = Modifier.weight(1f),
                onClick = { onTab(DroidTab.Projects) },
            )
            Box(
                modifier = Modifier.padding(horizontal = AssisterSpacing.columnInset)
                    .size(AssisterSizes.Android.micButton)
                    .drawBehind {
                        if (recording) drawCircle(
                            color = colors.accent.copy(alpha = 0.18f),
                            radius = size.minDimension / 2 + AssisterSpacing.columnInset.toPx(),
                        )
                    }
                    .background(colors.accent, CircleShape)
                    .clickable(role = Role.Button, onClick = onVoice)
                    .semantics {
                        contentDescription =
                            if (recording) "Голосовая команда, идёт запись" else "Голосовая команда"
                        toggleableState = ToggleableState(value = recording)
                    },
                contentAlignment = Alignment.Center,
                content = { NavIcon(icon = 4, color = colors.onAccent) },
            )
            NavItem(
                icon = 2,
                label = "Входящие",
                selected = selected == DroidTab.Inbox,
                modifier = Modifier.weight(1f),
                onClick = { onTab(DroidTab.Inbox) },
                count = count
            )
            NavItem(
                icon = 3,
                label = "Архив",
                selected = selected == DroidTab.Archive,
                modifier = Modifier.weight(1f),
                onClick = { onTab(DroidTab.Archive) },
            )
        },
    )
}

@Composable
private fun DroidNavPreview(selected: DroidTab?, count: Int = 0, recording: Boolean = false) {
    AssisterMobilePreview { DroidNav(selected, count, recording, {}, {}) }
}

@Composable
@Preview(name = "Моя неделя", widthDp = 412)
private fun DroidNav_WeekPreview() = DroidNavPreview(DroidTab.Week)

@Composable
@Preview(name = "Проекты", widthDp = 412)
private fun DroidNav_ProjectsPreview() = DroidNavPreview(DroidTab.Projects)

@Composable
@Preview(name = "Входящие со счётчиком", widthDp = 412)
private fun DroidNav_InboxPreview() = DroidNavPreview(DroidTab.Inbox, count = 3)

@Composable
@Preview(name = "Архив", widthDp = 412)
private fun DroidNav_ArchivePreview() = DroidNavPreview(DroidTab.Archive)

@Composable
@Preview(name = "Ничего не выбрано, запись", widthDp = 412)
private fun DroidNav_RecordingPreview() = DroidNavPreview(null, count = 1, recording = true)

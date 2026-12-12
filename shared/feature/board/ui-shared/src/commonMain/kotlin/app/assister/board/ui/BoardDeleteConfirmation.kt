package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object BoardDeleteConfirmationDimens {
    val width = AssisterSizes.Desktop.cardPanel
    val border = AssisterSizes.Stroke.hairline
    val padding = AssisterSpacing.xxl
    val sectionGap = AssisterSpacing.xl
    val buttonGap = AssisterSpacing.s
    val buttonPadding = AssisterSpacing.s
}

@Composable
fun BoardDeleteConfirmation(
    title: String,
    description: String,
    error: String?,
    deleting: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmDescription: String? = null,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.dialog
    val role = if (confirmDescription != null) Role.Button else null
    val confirmSemantics = if (confirmDescription != null) Modifier.semantics {
        contentDescription = confirmDescription
    } else Modifier
    Column(
        modifier = Modifier.width(BoardDeleteConfirmationDimens.width)
            .background(colors.surfaceRaised, shape)
            .border(BoardDeleteConfirmationDimens.border, colors.borderStrong, shape)
            .padding(BoardDeleteConfirmationDimens.padding),
        verticalArrangement = Arrangement.spacedBy(BoardDeleteConfirmationDimens.sectionGap),
        content = {
            Text(title, style = typography.screenTitle, color = colors.textPrimary)
            Text(description, style = typography.body, color = colors.textSecondary)
            if (error != null) Text(error, style = typography.caption, color = colors.danger)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(BoardDeleteConfirmationDimens.buttonGap, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = {
                    Text(
                        text = "Отмена",
                        modifier = Modifier.clickable(enabled = !deleting, role = role, onClick = onCancel)
                            .padding(BoardDeleteConfirmationDimens.buttonPadding),
                        style = typography.body,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Удалить",
                        modifier = Modifier.background(colors.danger, AssisterTheme.shapes.control).then(confirmSemantics)
                            .clickable(enabled = !deleting, role = role, onClick = onConfirm)
                            .padding(BoardDeleteConfirmationDimens.buttonPadding),
                        style = typography.bodyStrong,
                        color = colors.onAccent,
                    )
                },
            )
        },
    )
}

@Composable
@Preview(name = "Удаление карточки", widthDp = 392)
private fun BoardDeleteConfirmation_CardPreview() {
    AssisterPreview {
        BoardDeleteConfirmation("Удалить карточку?", "Карточка «Подготовить релиз» исчезнет с доски.", null, false, {}, {})
    }
}

@Composable
@Preview(name = "Удаление колонки", widthDp = 392)
private fun BoardDeleteConfirmation_ColumnPreview() {
    AssisterPreview {
        BoardDeleteConfirmation("Удалить колонку?", "Карточки из колонки «На проверке» будут перенесены в «Позже».", null, false, {}, {})
    }
}

@Composable
@Preview(name = "Ошибка удаления проекта", widthDp = 392)
private fun BoardDeleteConfirmation_ProjectErrorPreview() {
    AssisterPreview {
        BoardDeleteConfirmation(
            title = "Удалить проект?",
            description = "Проект «Первый прототип», его колонки и карточки будут удалены.",
            error = "Не удалось удалить проект. Попробуйте ещё раз.",
            deleting = false,
            onCancel = {},
            onConfirm = {},
        )
    }
}

@Composable
@Preview(name = "Удаление выполняется", widthDp = 392)
private fun BoardDeleteConfirmation_DeletingPreview() {
    AssisterPreview {
        BoardDeleteConfirmation("Удалить карточку?", "Карточка «Подготовить релиз» исчезнет с доски.", null, true, {}, {})
    }
}

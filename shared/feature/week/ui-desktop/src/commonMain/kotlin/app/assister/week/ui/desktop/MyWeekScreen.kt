package app.assister.week.ui.desktop

import app.assister.week.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekIntent
import app.assister.week.api.MyWeekUiState
import app.assister.week.ui.preview.previewMyWeek
import kotlinx.collections.immutable.persistentListOf
import app.assister.week.ui.preview.previewFridayReview

private object MyWeekScreenDimens {
    val spacingXl = AssisterSpacing.xl
    val spacingL = AssisterSpacing.l
}

@Composable
fun MyWeekScreen(state: MyWeekUiState, onIntent: (MyWeekIntent) -> Unit, modifier: Modifier = Modifier) {
    val screenModifier = modifier.background(AssisterTheme.colors.bgBase)
    when (state) {
        MyWeekUiState.Loading -> AssisterStateMessage("Загрузка недели…", screenModifier)
        MyWeekUiState.Error -> AssisterStateMessage("Не удалось загрузить неделю", screenModifier, onRetry = { onIntent(MyWeekIntent.Retry) })
        is MyWeekUiState.Content -> Row(screenModifier) {
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(horizontal = MyWeekScreenDimens.spacingXl, vertical = MyWeekScreenDimens.spacingL),
                verticalArrangement = Arrangement.spacedBy(MyWeekScreenDimens.spacingL),
                content = {
                    MyWeekHeader(state, onIntent)
                    state.fridayReview?.let { FridayReviewSection(it, onIntent) }
                    if (state.groups.isEmpty()) {
                        Text("На этой неделе пока нет карточек", style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
                    }
                    state.groups.forEach { group -> androidx.compose.runtime.key(group.projectId) { MyWeekGroup(group, state.selectedCardId, onIntent, showReview = state.fridayReview != null) } }
                },
            )
            MyWeekSummary(state.summary)
        }
    }
}

@Composable
@Preview(name = "Моя неделя", widthDp = 940, heightDp = 670)
private fun MyWeekScreen_CardsPreview() {
    AssisterPreview(padding = 0.dp) {
        MyWeekScreen(previewMyWeek, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Пустая неделя", widthDp = 940, heightDp = 670)
private fun MyWeekScreen_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        MyWeekScreen(previewMyWeek.copy(groups = persistentListOf()), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Загрузка", widthDp = 940, heightDp = 670)
private fun MyWeekScreen_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        MyWeekScreen(MyWeekUiState.Loading, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка", widthDp = 940, heightDp = 670)
private fun MyWeekScreen_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        MyWeekScreen(MyWeekUiState.Error, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Пятничный обзор", widthDp = 940, heightDp = 670)
private fun MyWeekScreen_FridayReviewPreview() {
    AssisterPreview(padding = 0.dp) { MyWeekScreen(previewMyWeek.copy(fridayReview = previewFridayReview), {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Без выбранной карточки", widthDp = 940, heightDp = 670)
private fun MyWeekScreen_NoSelectionPreview() {
    AssisterPreview(padding = 0.dp) { MyWeekScreen(previewMyWeek.copy(selectedCardId = null, hideCompleted = false), {}, Modifier.fillMaxSize()) }
}

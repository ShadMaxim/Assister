package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectItem
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.collections.immutable.ImmutableList

@Composable
fun BoardContent(component: BoardComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    BoardScreen(state = state, onIntent = component::onIntent, modifier = modifier)
}

@Composable
internal fun BoardScreen(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    Row(modifier.background(colors.bgBase)) {
        when (state) {
            BoardUiState.Loading -> Box(Modifier.fillMaxSize())
            is BoardUiState.Content -> {
                ProjectsSidebar(projects = state.projects, onIntent = onIntent)
                Box(Modifier.width(AssisterSizes.Stroke.hairline).fillMaxHeight().background(colors.borderDefault))
                val board = state.board
                if (board == null) {
                    EmptyBoard(Modifier.weight(1f).fillMaxHeight())
                } else {
                    BoardArea(board = board, weekLabel = state.weekLabel, onIntent = onIntent, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ProjectsSidebar(projects: ImmutableList<ProjectItem>, onIntent: (BoardIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(
        modifier = Modifier
            .width(AssisterSizes.Desktop.sidebar)
            .fillMaxHeight()
            .background(colors.surfaceSidebar)
            .padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.l),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
    ) {
        Text("Assister", style = typography.bodyStrong, modifier = Modifier.padding(horizontal = AssisterSpacing.s))
        Text(
            text = "ПРОЕКТЫ",
            style = typography.label,
            color = colors.textMuted,
            modifier = Modifier.padding(start = AssisterSpacing.s, top = AssisterSpacing.l, bottom = AssisterSpacing.xs),
        )
        projects.forEach { project ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AssisterSizes.Desktop.navItem)
                    .background(if (project.isSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                    .clickable { onIntent(BoardIntent.SelectProject(project.id)) }
                    .padding(horizontal = AssisterSpacing.s),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = project.name,
                    style = if (project.isSelected) typography.bodyStrong else typography.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SubmitField(
            placeholder = "+ Новый проект",
            onSubmit = { onIntent(BoardIntent.CreateProject(it)) },
            modifier = Modifier.fillMaxWidth().padding(top = AssisterSpacing.s),
        )
    }
}

@Composable
private fun BoardArea(
    board: BoardItem,
    weekLabel: String,
    onIntent: (BoardIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(
        modifier = modifier.fillMaxHeight().padding(AssisterSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
            Text(board.projectName, style = typography.screenTitle)
            Text("$weekLabel · ${board.progressLabel}", style = typography.meta, color = colors.textMuted)
        }
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
        ) {
            board.columns.forEach { column ->
                BoardColumn(column = column, onIntent = onIntent)
            }
            SubmitField(
                placeholder = "+ Колонка",
                onSubmit = { onIntent(BoardIntent.AddColumn(it)) },
                modifier = Modifier.width(AssisterSizes.Desktop.column),
            )
        }
    }
}

@Composable
private fun BoardColumn(column: ColumnItem, onIntent: (BoardIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(
        modifier = Modifier.width(AssisterSizes.Desktop.column).fillMaxHeight().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem).padding(horizontal = AssisterSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = column.title.uppercase(),
                style = typography.columnTitle,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(column.counter, style = typography.meta, color = colors.textMuted)
        }
        column.progress?.let { progress ->
            Box(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.progress).background(colors.track)) {
                Box(Modifier.fillMaxWidth(progress).height(AssisterSizes.Stroke.progress).background(colors.accent))
            }
        }
        column.cards.forEach { card ->
            BoardCard(card = card, onIntent = onIntent)
        }
        SubmitField(
            placeholder = "+ карточка",
            onSubmit = { onIntent(BoardIntent.AddCard(column.id, it)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BoardCard(card: CardItem, onIntent: (BoardIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.card
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised, shape)
            .border(AssisterSizes.Stroke.hairline, colors.borderDefault, shape)
            .padding(AssisterSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        AssisterCheckbox(
            checked = card.isDone,
            onCheckedChange = { onIntent(BoardIntent.SetCardDone(card.id, it)) },
            modifier = Modifier.padding(top = AssisterSizes.Stroke.progress),
        )
        Text(
            text = card.title,
            style = AssisterTheme.typography.listTitle,
            color = if (card.isDone) colors.textDone else colors.textPrimary,
            textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None,
        )
    }
}

@Composable
private fun EmptyBoard(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            text = "Создайте первый проект в панели слева",
            style = AssisterTheme.typography.body,
            color = AssisterTheme.colors.textMuted,
        )
    }
}

/** Поле ввода, которое отправляет непустой текст и очищается. Текст поля — локальное состояние UI. */
@Composable
private fun SubmitField(placeholder: String, onSubmit: (String) -> Unit, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf("") }
    AssisterTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = placeholder,
        onSubmit = {
            if (text.isNotBlank()) {
                onSubmit(text.trim())
                text = ""
            }
        },
        modifier = modifier,
    )
}

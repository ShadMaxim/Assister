package app.assister.root.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectItem
import app.assister.board.api.ProjectColor
import app.assister.board.ui.BoardContent
import app.assister.board.ui.ArchiveContent
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.ui.InboxContent
import app.assister.root.api.RootComponent
import app.assister.week.api.MyWeekIntent
import app.assister.week.ui.MyWeekContent
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState

@Composable
fun RootContent(component: RootComponent, modifier: Modifier = Modifier) {
    val stack by component.stack.subscribeAsState()
    val board = (stack.items.first { it.instance is RootComponent.Child.Board }.instance as RootComponent.Child.Board).component
    val state by board.uiState.collectAsState()
    val archiveSelected = stack.active.instance is RootComponent.Child.Archive
    val inboxSelected = stack.active.instance is RootComponent.Child.Inbox
    val inboxState = component.inbox.uiState.collectAsState()
    val inboxOpenCount by remember(inboxState) { derivedStateOf { inboxState.value.openCount } }
    val onBoardIntent: (BoardIntent) -> Unit = { intent ->
        if (intent is BoardIntent.SelectProject || intent == BoardIntent.OpenProjectDialog) component.showBoard()
        board.onIntent(intent)
    }
    val activeWeekArchive = (stack.active.instance as? RootComponent.Child.WeekArchive)?.component
    val activeMyWeek = (stack.active.instance as? RootComponent.Child.MyWeek)?.component
    val selectedProject = (state as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }
    DesktopShell(
        state, onBoardIntent, modifier.fillMaxSize(), archiveSelected, component::showArchive,
        onShowWeekArchive = selectedProject?.let { project -> { week -> component.showWeekArchive(project.id, project.name, week) } },
        onMoveWeek = activeWeekArchive?.let { archive -> { offset -> archive.moveWeek(offset) } },
        onMoveArchiveCard = activeWeekArchive?.let { archive -> { offset -> archive.moveCard(offset) } },
        onReturnArchiveCard = activeWeekArchive?.let { archive -> { archive.returnCard() } },
        onShowBoard = component::showBoard,
        myWeekSelected = activeMyWeek != null,
        onShowMyWeek = component::showMyWeek,
        onMyWeekIntent = activeMyWeek?.let { week -> week::onIntent },
        inboxSelected = inboxSelected,
        inboxOpenCount = inboxOpenCount,
        onShowInbox = component::showInbox,
    ) {
        Children(stack = stack, modifier = Modifier.fillMaxSize()) { child ->
            when (val instance = child.instance) {
                is RootComponent.Child.Board -> Column(Modifier.fillMaxSize()) {
                    if (selectedProject != null) {
                        Text("Архив недели", Modifier.clickable { component.showWeekArchive(selectedProject.id, selectedProject.name) }
                            .padding(AssisterSpacing.s), style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
                    }
                    BoardContent(instance.component, Modifier.weight(1f).fillMaxWidth())
                }
                is RootComponent.Child.Archive -> ArchiveContent(instance.component, component::showBoard, Modifier.fillMaxSize())
                is RootComponent.Child.WeekArchive -> WeekArchiveContent(instance.component, { if (instance.component.uiState.value.isInbox) component.showInbox() else component.showBoard() }, Modifier.fillMaxSize())
                is RootComponent.Child.MyWeek -> MyWeekContent(instance.component, Modifier.fillMaxSize())
                is RootComponent.Child.Inbox -> Column(Modifier.fillMaxSize()) {
                    Text("Архив входящих", Modifier.clickable { component.showInboxArchive() }.padding(AssisterSpacing.s),
                        style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
                    InboxContent(instance.component, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
internal fun DesktopShell(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    modifier: Modifier = Modifier,
    archiveSelected: Boolean = false,
    onShowArchive: () -> Unit = {},
    onSearch: (() -> Unit)? = null,
    onVoice: (() -> Unit)? = null,
    onShowWeekArchive: ((String?) -> Unit)? = null,
    onMoveWeek: ((Int) -> Unit)? = null,
    onMoveArchiveCard: ((Int) -> Unit)? = null,
    onReturnArchiveCard: (() -> Unit)? = null,
    onShowBoard: () -> Unit = {},
    myWeekSelected: Boolean = false,
    onShowMyWeek: () -> Unit = {},
    onMyWeekIntent: ((MyWeekIntent) -> Unit)? = null,
    inboxSelected: Boolean = false,
    inboxOpenCount: Int? = null,
    onShowInbox: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val colors = AssisterTheme.colors
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Column(modifier.background(colors.bgBase).onPreviewKeyEvent { event ->
        val contentState = state as? BoardUiState.Content
        if (contentState?.projectDialogOpen == true) false
        else myWeekShortcut(event, onMyWeekIntent) || weekArchiveShortcut(event, onMoveWeek, onMoveArchiveCard, onReturnArchiveCard) || commandShortcut(event, onSearch, onVoice) || (contentState != null && projectShortcut(event, contentState, onIntent))
    }.focusRequester(focusRequester).focusable()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            DesktopSidebar(
                state, onIntent, archiveSelected, onShowArchive, myWeekSelected, onShowMyWeek,
                inboxSelected, inboxOpenCount, onShowInbox,
            )
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!inboxSelected) {
                    val projectName = (state as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }?.name
                    val hint = if (projectName != null && !archiveSelected) {
                        "Найти или скомандовать: «добавь … в проект $projectName на следующую неделю»"
                    } else "Найти или скомандовать…"
                    DeskCommandBar(hint, onSearch, onVoice, Modifier.fillMaxWidth().padding(start = AssisterSpacing.xl, end = AssisterSpacing.xl, top = AssisterSpacing.l))
                }
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            }
        }
        val hints = when {
            inboxSelected -> "↓ — к списку · J/K — выбрать · M — разобрать · X — выполнить"
            myWeekSelected -> "↑↓ — выбрать · ↵ — открыть в проекте"
            else -> statusHints(state, archiveSelected)
        }
        DeskStatus(hints, Modifier.fillMaxWidth())
    }
    if (state is BoardUiState.Content && state.projectDialogOpen) {
        NewProjectDialog(state, onIntent)
    } else if (state is BoardUiState.Content) {
        state.weekSummary?.let { summary ->
            WeekSummaryDialog(
                summary,
                onOpenArchive = onShowWeekArchive?.let { open -> {
                    onIntent(BoardIntent.DismissWeekSummary(summary.weekStart))
                    open(summary.weekStart)
                } },
            ) {
                onIntent(BoardIntent.DismissWeekSummary(summary.weekStart))
                onShowBoard()
            }
        }
    }
}

/** ↑/↓ выбирают строку «Моей недели», Enter открывает её в проекте. */
internal fun myWeekShortcut(event: KeyEvent, onIntent: ((MyWeekIntent) -> Unit)?): Boolean {
    if (onIntent == null || event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || event.isShiftPressed) return false
    onIntent(when (event.key) {
        Key.DirectionUp -> MyWeekIntent.MoveSelection(-1)
        Key.DirectionDown -> MyWeekIntent.MoveSelection(1)
        Key.Enter, Key.NumPadEnter -> MyWeekIntent.OpenCard()
        else -> return false
    })
    return true
}

internal fun weekArchiveShortcut(
    event: KeyEvent,
    onMoveWeek: ((Int) -> Unit)?,
    onMoveCard: ((Int) -> Unit)? = null,
    onReturnCard: (() -> Unit)? = null,
): Boolean {
    if (onMoveWeek == null || event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed) return false
    if (event.isShiftPressed) {
        if (event.key != Key.R || onReturnCard == null) return false
        onReturnCard()
        return true
    }
    when (event.key) {
        Key.LeftBracket -> onMoveWeek(1)
        Key.RightBracket -> onMoveWeek(-1)
        Key.DirectionUp -> onMoveCard?.invoke(-1) ?: return false
        Key.DirectionDown -> onMoveCard?.invoke(1) ?: return false
        else -> return false
    }
    return true
}

internal fun commandShortcut(event: KeyEvent, onSearch: (() -> Unit)?, onVoice: (() -> Unit)?): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isShiftPressed || event.isCtrlPressed) return false
    val action = when {
        event.key == Key.K && event.isMetaPressed && !event.isAltPressed -> onSearch
        event.key == Key.Spacebar && event.isAltPressed && !event.isMetaPressed -> onVoice
        else -> null
    } ?: return false
    action()
    return true
}

internal fun projectShortcut(event: KeyEvent, state: BoardUiState.Content, onIntent: (BoardIntent) -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown || !event.isMetaPressed || event.isAltPressed || event.isCtrlPressed || event.isShiftPressed) return false
    val index = when (event.key) {
        Key.One -> 0
        Key.Two -> 1
        Key.Three -> 2
        Key.Four -> 3
        Key.Five -> 4
        else -> return false
    }
    val ordered = state.projects.filter { it.isPinned } + state.projects.filterNot { it.isPinned }
    val project = ordered.getOrNull(index) ?: return false
    onIntent(BoardIntent.SelectProject(project.id))
    return true
}

@Composable
private fun DesktopSidebar(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    archiveSelected: Boolean,
    onShowArchive: () -> Unit,
    myWeekSelected: Boolean,
    onShowMyWeek: () -> Unit,
    inboxSelected: Boolean,
    inboxOpenCount: Int?,
    onShowInbox: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Box(Modifier.width(AssisterSizes.Desktop.sidebar).fillMaxHeight().background(colors.surfaceSidebar)) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.l),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl),
        ) {
            Text("Assister", style = typography.bodyStrong, modifier = Modifier.padding(horizontal = AssisterSpacing.s))
            Column {
                Box(
                    Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem)
                        .background(if (myWeekSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                        .semantics { selected = myWeekSelected }.clickable(onClick = onShowMyWeek)
                        .padding(horizontal = AssisterSpacing.s), contentAlignment = Alignment.CenterStart,
                ) { Text("Моя неделя", style = if (myWeekSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) }
                Row(
                    Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem)
                        .background(if (inboxSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                        .semantics { selected = inboxSelected }.clickable(onClick = onShowInbox)
                        .padding(horizontal = AssisterSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Входящие",
                        Modifier.weight(1f),
                        style = if (inboxSelected) typography.bodyStrong else typography.body,
                        color = colors.textPrimary,
                    )
                    inboxOpenCount?.let { count ->
                        Text(count.toString(), style = typography.label, color = colors.textMuted)
                    }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (state == BoardUiState.Loading) AssisterStateMessage("Загрузка проектов…")
                if (state == BoardUiState.ProjectsError || (state is BoardUiState.Content && state.projectsError)) {
                    AssisterStateMessage("Не удалось загрузить проекты", onRetry = { onIntent(BoardIntent.RetryProjects) })
                }
                if (state is BoardUiState.Content) {
                    val projectsActive = !archiveSelected && !myWeekSelected && !inboxSelected
                    val pinned = state.projects.filter { it.isPinned }
                    val other = state.projects.filterNot { it.isPinned }
                    if (pinned.isNotEmpty()) {
                        ProjectGroupLabel("ЗАКРЕПЛЁННЫЕ")
                        pinned.forEach { project -> ProjectNavigationItem(project.copy(isSelected = project.isSelected && projectsActive), onIntent) }
                    }
                    ProjectGroupLabel("ПРОЕКТЫ")
                    if (state.projects.isEmpty()) Text("Проектов пока нет", style = typography.caption, color = colors.textMuted, modifier = Modifier.padding(horizontal = AssisterSpacing.s))
                    other.forEach { project -> ProjectNavigationItem(project.copy(isSelected = project.isSelected && projectsActive), onIntent) }
                    Box(
                        Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem)
                            .clickable { onIntent(BoardIntent.OpenProjectDialog) }
                            .padding(horizontal = AssisterSpacing.s),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text("+ Новый проект", style = typography.body, color = colors.textMuted) }
                }
            }
            Column {
                Box(
                    Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem)
                        .background(if (archiveSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                        .semantics { selected = archiveSelected }.clickable(onClick = onShowArchive)
                        .padding(horizontal = AssisterSpacing.s), contentAlignment = Alignment.CenterStart,
                ) { Text("Архив проектов", style = if (archiveSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) }
                UnavailableNavigationItem("Настройки")
            }
        }
        Box(
            Modifier.align(Alignment.CenterEnd).width(AssisterSizes.Stroke.hairline)
                .fillMaxHeight().background(colors.borderDefault),
        )
    }
}

@Composable
private fun UnavailableNavigationItem(title: String) {
    Box(
        Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem)
            .semantics { disabled() }.padding(horizontal = AssisterSpacing.s),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(title, style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
    }
}

@Composable
private fun ProjectGroupLabel(title: String) {
    Text(
        title,
        style = AssisterTheme.typography.label,
        color = AssisterTheme.colors.textMuted,
        modifier = Modifier.padding(start = AssisterSpacing.s, top = AssisterSpacing.xs, bottom = AssisterSpacing.xs),
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ProjectNavigationItem(project: ProjectItem, onIntent: (BoardIntent) -> Unit) {
    val colors = AssisterTheme.colors
    var menuExpanded by remember(project.id) { mutableStateOf(false) }
    val color = when (project.color) {
        ProjectColor.Green -> colors.projects.green
        ProjectColor.Blue -> colors.projects.blue
        ProjectColor.Yellow -> colors.projects.yellow
        ProjectColor.Pink -> colors.projects.pink
        ProjectColor.Violet -> colors.projects.violet
        ProjectColor.Teal -> colors.projects.teal
    }
    Box {
        Row(
            modifier = Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem)
                .background(if (project.isSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                .semantics { selected = project.isSelected }
                .onPointerEvent(PointerEventType.Press) { event ->
                    if (event.buttons.isSecondaryPressed) menuExpanded = true
                }
                .clickable { onIntent(BoardIntent.SelectProject(project.id)) }
                .padding(start = AssisterSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        ) {
            Box(Modifier.width(AssisterSizes.Desktop.projectDot).height(AssisterSizes.Desktop.projectDot).background(color, AssisterTheme.shapes.tag))
            Text(
                text = project.name,
                style = if (project.isSelected) AssisterTheme.typography.bodyStrong else AssisterTheme.typography.body,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.width(AssisterSizes.Desktop.navItem).fillMaxHeight()
                    .semantics { contentDescription = "Действия проекта ${project.name}" }
                    .clickable { menuExpanded = true },
                contentAlignment = Alignment.Center,
            ) { Text("⋮", color = colors.textMuted, style = AssisterTheme.typography.body) }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = colors.surfaceRaised) {
            DropdownMenuItem(
                text = { Text(if (project.isPinned) "Открепить" else "Закрепить", color = colors.textPrimary) },
                onClick = { menuExpanded = false; onIntent(BoardIntent.SetProjectPinned(project.id, !project.isPinned)) },
            )
            DropdownMenuItem(
                text = { Text("Архивировать", color = colors.textPrimary) },
                onClick = { menuExpanded = false; onIntent(BoardIntent.ArchiveProject(project.id)) },
            )
            listOf(
                ProjectColor.Green to "Зелёный",
                ProjectColor.Blue to "Синий",
                ProjectColor.Yellow to "Жёлтый",
                ProjectColor.Pink to "Розовый",
                ProjectColor.Violet to "Фиолетовый",
                ProjectColor.Teal to "Бирюзовый",
            ).forEach { (choice, title) ->
                DropdownMenuItem(
                    text = { Text(if (choice == project.color) "✓ $title" else title, color = colors.textPrimary) },
                    onClick = { menuExpanded = false; onIntent(BoardIntent.SetProjectColor(project.id, choice)) },
                )
            }
        }
    }
}

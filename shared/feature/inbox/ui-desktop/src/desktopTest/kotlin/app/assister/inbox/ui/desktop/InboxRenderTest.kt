package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.board.api.UndoNoticeItem
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxCardItem
import app.assister.inbox.api.InboxColumnItem
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxTriageItem
import app.assister.inbox.api.InboxUiState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class InboxRenderTest {
    @Test
    fun showsEmptyAndPopulatedInboxAndDispatchesKeyboardAndCheckboxActions() {
        val state = mutableStateOf(InboxUiState(loading = false, openCount = 0))
        val intents = mutableListOf<InboxIntent>()
        val scene = ImageComposeScene(width = 1232, height = 930, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                InboxScreen(state.value, { intent ->
                    intents += intent
                    if (intent is InboxIntent.EditDraft) state.value = state.value.copy(draft = intent.text)
                }, Modifier.fillMaxSize().background(AssisterTheme.colors.bgBase))
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun texts() = all().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map(AnnotatedString::text) }
            fun input() = all().first { it.config.getOrNull(SemanticsActions.SetText) != null }

            save(scene, "inbox-empty")
            assertTrue("Во входящих пока нет задач" in texts())
            assertEquals(true, input().config.getOrNull(SemanticsProperties.Focused))
            requireNotNull(input().config[SemanticsActions.SetText].action)(AnnotatedString("Продлить домен"))
            scene.render()
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            assertEquals(listOf(InboxIntent.EditDraft("Продлить домен"), InboxIntent.Submit), intents)

            state.value = InboxUiState(
                loading = false,
                cards = persistentListOf(
                    InboxCardItem("voice", "Посмотреть доклад про Compose Hot Reload", "голос · 26.11", false),
                    InboxCardItem("manual", "Идея: виджет «Моя неделя» на рабочий стол", "быстрый ввод · 27.11", false),
                    InboxCardItem("domain", "Продлить домен", "быстрый ввод · 28.11", false),
                    InboxCardItem("done", "Вернуть книгу в библиотеку", "быстрый ввод · 25.11 · выполнено 25.11", true),
                ),
                openCount = 3,
                doneCount = 1,
                weekNumber = 48,
            )
            save(scene, "inbox")
            assertTrue("3 открыто · 1 выполнено · в архив входящих при закрытии недели" in texts())
            assertTrue("голос · 26.11" in texts())
            assertTrue("Вернуть книгу в библиотеку" in texts())
            val completed = all().single { it.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On }
            requireNotNull(completed.config[SemanticsActions.OnClick].action)()
            assertEquals(InboxIntent.SetDone("done", false), intents.last())
        } finally {
            scene.close()
        }
    }

    @Test
    fun opensTriageAndUsesDigitsDeadlineEnterAndUndo() {
        val cardId = "talk"
        val board = persistentListOf(
            InboxCardItem(cardId, "Посмотреть доклад про Compose Hot Reload", "голос · 26.11", false),
            InboxCardItem("domain", "Продлить домен", "быстрый ввод · 28.11", false),
        )
        val projects = persistentListOf(
            ProjectItem("android", "Android", false),
            ProjectItem("assister", "Assister", false, ProjectColor.Blue),
            ProjectItem("home", "Дом", false, ProjectColor.Yellow),
        )
        val columns = persistentListOf(
            InboxColumnItem("current", "Текущая неделя", true),
            InboxColumnItem("next", "Следующая неделя", false),
            InboxColumnItem("later", "Позже", false),
        )
        val initial = InboxUiState(loading = false, openCount = 2, cards = board)
        val state = mutableStateOf(initial)
        val intents = mutableListOf<InboxIntent>()
        val scene = ImageComposeScene(width = 1232, height = 930, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                InboxScreen(state.value, { intent ->
                    intents += intent
                    val ui = state.value
                    val triage = ui.triage
                    state.value = when (intent) {
                        is InboxIntent.MoveSelection -> ui.copy(selectedCardId = cardId)
                        is InboxIntent.OpenTriage -> ui.copy(
                            triage = InboxTriageItem(
                                cardId = cardId, cardTitle = board.first().title, source = "голос · 26.11, 21:14",
                                deadline = "", deadlineInvalid = false, projects = projects, columns = persistentListOf(),
                                projectSelected = false, destinationsLoading = false, destinationsFailed = false,
                                saving = false, canMove = false, error = null,
                            ),
                        )
                        is InboxIntent.ChooseProjectByNumber -> ui.copy(
                            triage = triage?.copy(
                                projects = projects.replacingAt(intent.number - 1, projects[intent.number - 1].copy(isSelected = true)),
                                columns = columns, projectSelected = true, canMove = true,
                            ),
                        )
                        is InboxIntent.ChooseColumn -> ui.copy(
                            triage = triage?.copy(
                                columns = persistentListOf(
                                    columns[0].copy(selected = false), columns[1].copy(selected = true), columns[2],
                                ),
                            ),
                        )
                        is InboxIntent.EditDeadline -> ui.copy(triage = triage?.copy(deadline = intent.text))
                        InboxIntent.KeepInInbox -> ui.copy(triage = null)
                        InboxIntent.MoveToProject -> ui.copy(
                            triage = null, cards = board.removingAt(0), openCount = 1,
                            undoNotice = UndoNoticeItem(8, "Перемещено «доклад»", "Assister · Следующая неделя"),
                        )
                        is InboxIntent.UndoMove -> initial
                        else -> ui
                    }
                }, Modifier.fillMaxSize().background(AssisterTheme.colors.bgBase))
            }
        }
        try {
            fun render() { repeat(3) { scene.render() } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun key(key: Key, meta: Boolean = false) {
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isMetaPressed = meta))
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isMetaPressed = meta))
                render()
            }
            fun action(text: String) = all().first { button ->
                button.config.getOrNull(SemanticsActions.OnClick) != null &&
                    nodes(button).any { child ->
                        child.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
                    }
            }
            fun click(text: String) {
                requireNotNull(action(text).config[SemanticsActions.OnClick].action)()
                render()
            }

            render()
            key(Key.DirectionDown)
            key(Key.M)
            assertEquals(listOf(InboxIntent.MoveSelection(1), InboxIntent.OpenTriage()), intents)
            key(Key.Two)
            assertEquals(InboxIntent.ChooseProjectByNumber(2), intents.last())
            click("Следующая неделя")
            assertEquals(InboxIntent.ChooseColumn("next"), intents.last())
            key(Key.D)
            val deadline = all().first {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Дедлайн") == true &&
                    it.config.getOrNull(SemanticsActions.OnClick) != null
            }
            assertEquals(true, deadline.config.getOrNull(SemanticsProperties.Focused))
            assertTrue(deadline.config.getOrNull(SemanticsActions.SetText) == null)
            requireNotNull(deadline.config[SemanticsActions.OnClick].action)()
            render()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Дата дедлайна" } == true })
            click("Отмена")
            assertFalse(InboxIntent.MoveToProject in intents)
            save(scene, "inbox-triage")
            assertTrue(requireNotNull(action("Оставить").config[SemanticsActions.RequestFocus].action)())
            render()
            key(Key.Enter)
            assertEquals(InboxIntent.KeepInInbox, intents.last())
            assertEquals(2, state.value.openCount)

            click(board.first().title)
            assertEquals(InboxIntent.OpenTriage(cardId), intents.last())
            key(Key.Two)
            key(Key.Enter)
            assertEquals(InboxIntent.MoveToProject, intents.last())
            assertEquals(1, state.value.openCount)
            key(Key.Z, meta = true)
            assertEquals(InboxIntent.UndoMove(8), intents.last())
            assertEquals(2, state.value.openCount)
        } finally {
            scene.close()
        }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    private fun save(scene: ImageComposeScene, name: String) {
        val image = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
        val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
        File(dir, "$name.png").writeBytes(image.bytes)
    }
}

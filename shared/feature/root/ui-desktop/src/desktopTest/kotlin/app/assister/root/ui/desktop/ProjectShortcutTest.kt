package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.AnnotatedString
import app.assister.core.ui.components.AssisterTextField
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.AssisterFormFactor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf

@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
class ProjectShortcutTest {
    @Test
    fun usesSidebarOrderAndIgnoresUnavailableOrModifiedShortcuts() {
        val state = BoardUiState.Content("", persistentListOf(
            ProjectItem("a", "A", true), ProjectItem("b", "B", false, isPinned = true),
            ProjectItem("c", "C", false), ProjectItem("d", "D", false, isPinned = true),
        ), null)
        val intents = mutableListOf<BoardIntent>()
        fun send(key: Key, meta: Boolean = true, shift: Boolean = false) =
            projectShortcut(KeyEvent(key, KeyEventType.KeyDown, isMetaPressed = meta, isShiftPressed = shift), state, intents::add)
        assertTrue(send(Key.One))
        assertTrue(send(Key.Two))
        assertTrue(send(Key.Three))
        assertTrue(send(Key.Four))
        assertFalse(send(Key.Five))
        assertFalse(send(Key.One, meta = false))
        assertFalse(send(Key.One, shift = true))
        assertEquals(listOf("b", "d", "a", "c"), intents.map { (it as BoardIntent.SelectProject).projectId })
    }
    @Test
    fun shortcutIsHandledByFocusedDesktopShell() {
        val state = BoardUiState.Content("", persistentListOf(ProjectItem("a", "A", true)), null)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 800, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { Shell(state, intents::add, Modifier.fillMaxSize()) {} }
        }
        try {
            scene.render()
            scene.sendKeyEvent(KeyEvent(Key.One, KeyEventType.KeyDown, isMetaPressed = true))
            assertEquals(listOf("a"), intents.map { (it as BoardIntent.SelectProject).projectId })
        } finally { scene.close() }
    }

    @Test
    fun shortcutWorksWhileTextFieldHasFocus() {
        val state = BoardUiState.Content("", persistentListOf(ProjectItem("a", "A", true)), null)
        val intents = mutableListOf<BoardIntent>()
        var draft by mutableStateOf("")
        val scene = ImageComposeScene(width = 800, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                Shell(state, intents::add, Modifier.fillMaxSize()) {
                    AssisterTextField(draft, { draft = it }, "Черновик", {})
                }
            }
        }
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        try {
            scene.render()
            val field = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                .first { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(field.config[SemanticsActions.RequestFocus].action)()
            requireNotNull(field.config[SemanticsActions.SetText].action)(AnnotatedString("Текст"))
            scene.render()
            scene.sendKeyEvent(KeyEvent(Key.One, KeyEventType.KeyDown, isMetaPressed = true))
            assertEquals("Текст", draft)
            assertEquals("a", (intents.single() as BoardIntent.SelectProject).projectId)
        } finally { scene.close() }
    }

}

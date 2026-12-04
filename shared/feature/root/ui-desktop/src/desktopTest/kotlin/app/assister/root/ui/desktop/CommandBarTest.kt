package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CommandBarTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun unavailableActionsAreDisabledAndBarHandlesLongHint() {
        val hint = mutableStateOf("Найти или скомандовать…")
        val scene = ImageComposeScene(width = 340, height = 100, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { CommandBar(hint.value, null, null, Modifier.fillMaxWidth()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun description(text: String) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true }
            scene.render()
            val search = description("Поиск и команды недоступны")
            val voice = description("Голосовая команда недоступна")
            assertTrue(search.config.getOrNull(SemanticsProperties.Disabled) != null)
            assertTrue(voice.config.getOrNull(SemanticsProperties.Disabled) != null)
            assertEquals(44, search.size.height)
            assertEquals(30, voice.size.height)
            val before = voice.positionInRoot
            hint.value = "Найти или скомандовать: «добавь очень длинное название проекта на следующую неделю»"
            scene.render()
            assertEquals(before, description("Голосовая команда недоступна").positionInRoot)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "command-bar-narrow.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally { scene.close() }
    }
    @Test fun enabledActionsCanReceiveFocusAndInvokeHandlers() {
        var searches = 0
        var voices = 0
        val scene = ImageComposeScene(width = 600, height = 100, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { CommandBar("Найти", { searches++ }, { voices++ }, Modifier.fillMaxWidth()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            scene.render()
            val search = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Поиск и команды") == true }
            val voice = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Голосовая команда") == true }
            assertTrue(requireNotNull(search.config[SemanticsActions.RequestFocus].action)())
            requireNotNull(search.config[SemanticsActions.OnClick].action)()
            assertTrue(requireNotNull(voice.config[SemanticsActions.RequestFocus].action)())
            requireNotNull(voice.config[SemanticsActions.OnClick].action)()
            assertEquals(1, searches)
            assertEquals(1, voices)
        } finally { scene.close() }
    }
    @Test fun shortcutsRunOnlyWhenAvailableAndModifiersMatch() {
        var searches = 0
        var voices = 0
        fun event(key: Key, meta: Boolean = false, alt: Boolean = false, shift: Boolean = false) =
            KeyEvent(key, KeyEventType.KeyDown, isMetaPressed = meta, isAltPressed = alt, isShiftPressed = shift)
        assertFalse(commandShortcut(event(Key.K, meta = true), null, null))
        assertFalse(commandShortcut(event(Key.Spacebar, alt = true), null, null))
        assertTrue(commandShortcut(event(Key.K, meta = true), { searches++ }, { voices++ }))
        assertTrue(commandShortcut(event(Key.Spacebar, alt = true), { searches++ }, { voices++ }))
        assertFalse(commandShortcut(event(Key.K, meta = true, shift = true), { searches++ }, { voices++ }))
        assertEquals(1, searches)
        assertEquals(1, voices)
        var quickAdds = 0
        assertFalse(commandShortcut(event(Key.N, meta = true, alt = true), { searches++ }, { voices++ }))
        assertFalse(commandShortcut(event(Key.N, meta = true), null, null) { quickAdds++ })
        assertTrue(commandShortcut(event(Key.N, meta = true, alt = true), null, null) { quickAdds++ })
        assertEquals(1, quickAdds)
    }
}

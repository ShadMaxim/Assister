package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DroidNavTest {
    @Test fun narrowPhoneKeepsMinimumTouchTargets() {
        val scene = ImageComposeScene(width = 320, height = 80, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { DroidNav(DroidTab.Week, 0, false, {}, {}) }
        }
        try {
            scene.render()
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            val targets = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertEquals(5, targets.size)
            assertTrue(targets.all { it.boundsInRoot.width >= 48f && it.boundsInRoot.height >= 48f })
        } finally { scene.close() }
    }

    @Test fun tabsCounterAndRecordingReactToState() {
        val selected = mutableStateOf(DroidTab.Projects)
        val count = mutableStateOf(3)
        val recording = mutableStateOf(false)
        var voiceClicks = 0
        val scene = ImageComposeScene(width = 412, height = 80, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                DroidNav(selected.value, count.value, recording.value, { selected.value = it }, { voiceClicks++ })
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun tab(label: String) = all().first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "droid-nav.png").writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val targets = all().filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertEquals(5, targets.size)
            assertTrue(targets.all { it.boundsInRoot.width >= 48f && it.boundsInRoot.height >= 48f })
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "3" } == true })
            val inbox = tab("Входящие")
            val inboxButton = targets.first { it.boundsInRoot.contains(inbox.boundsInRoot.center) }
            requireNotNull(inboxButton.config[SemanticsActions.OnClick].action)()
            assertEquals(DroidTab.Inbox, selected.value)
            count.value = 4
            recording.value = true
            scene.render()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "4" } == true })
            val mic = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Голосовая команда, идёт запись") }
            assertEquals(ToggleableState.On, mic.config.getOrNull(SemanticsProperties.ToggleableState))
            requireNotNull(mic.config[SemanticsActions.OnClick].action)()
            assertEquals(1, voiceClicks)
            File(dir, "droid-nav-recording.png").writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally { scene.close() }
    }
}

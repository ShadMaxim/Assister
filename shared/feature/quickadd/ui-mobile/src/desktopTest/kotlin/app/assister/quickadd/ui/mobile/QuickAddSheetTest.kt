package app.assister.quickadd.ui.mobile

import app.assister.quickadd.ui.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.*
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class QuickAddSheetTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    private val chips = persistentListOf(
        QuickAddChip(QuickAddChipKind.Project, "проект", "Входящие", options = persistentListOf(QuickAddOption(null, "Входящие", true), QuickAddOption("home", "Дом", false))),
        QuickAddChip(QuickAddChipKind.Column, "колонка", "Текущая неделя"),
        QuickAddChip(QuickAddChipKind.Deadline, "дедлайн", "не задан"),
    )
    @Test fun inputChipsSubmitAndDismiss() {
        var state by mutableStateOf(QuickAddUiState(chips = chips, message = "Без проекта задача уйдёт во «Входящие»."))
        val intents = mutableListOf<QuickAddIntent>()
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                QuickAddSheet(state, { intent ->
                    intents += intent
                    when (intent) {
                        is QuickAddIntent.EditText -> state = state.copy(text = intent.text)
                        is QuickAddIntent.ToggleChip -> state = state.copy(chips = persistentListOf(chips[0].copy(expanded = true), chips[1], chips[2]))
                        else -> Unit
                    }
                })
            }
        }
        try {
            var frame = 0L
            fun render() { repeat(20) { frame += 16_000_000; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun desc(value: String) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(value) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun click(node: SemanticsNode) { requireNotNull(node.config[SemanticsActions.OnClick].action)(); render() }
            render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-quick-add.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val input = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Текст задачи") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(input.config[SemanticsActions.SetText].action)(AnnotatedString("Купить батарейки")); render()
            assertEquals(QuickAddIntent.EditText("Купить батарейки"), intents.last())
            click(desc("проект: Входящие")); assertEquals(QuickAddIntent.ToggleChip(QuickAddChipKind.Project), intents.last())
            val home = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.contains("Дом") } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            click(home); assertEquals(QuickAddIntent.ChooseProject("home"), intents.last())
            click(desc("Добавить")); assertEquals(QuickAddIntent.Submit, intents.last())
            click(desc("Закрыть быстрый ввод")); assertEquals(QuickAddIntent.Dismiss, intents.last())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Надиктовать — скоро") == true && it.config.getOrNull(SemanticsProperties.Disabled) != null })
        } finally { scene.close() }
    }

    @Test fun deadlineEditorShowsPickerOnPhone() {
        val expanded = persistentListOf(chips[0], chips[1], chips[2].copy(expanded = true))
        val scene = ImageComposeScene(width = 360, height = 800, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { QuickAddSheet(QuickAddUiState(text = "Тест", chips = expanded), {}) }
        }
        try {
            repeat(10) { scene.render(it * 16_000_000L) }
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val picker = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Выбрать дату и время" } == true }
            assertTrue(picker.boundsInRoot.top >= 0f && picker.boundsInRoot.bottom <= 800f)
        } finally { scene.close() }
    }

    @Test fun delayedStoreUpdatesDoNotOverwriteNewerInput() {
        var state by mutableStateOf(QuickAddUiState())
        val intents = mutableListOf<QuickAddIntent>()
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { QuickAddSheet(state, intents::add) }
        }
        try {
            var time = 0L
            fun render() { repeat(5) { time += 16_000_000; scene.render(time) } }
            fun input() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.first {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Текст задачи") == true && it.config.getOrNull(SemanticsActions.SetText) != null
            }
            fun edit(text: String) { requireNotNull(input().config[SemanticsActions.SetText].action)(AnnotatedString(text)); render() }
            render(); edit("A"); edit("AB")
            state = state.copy(text = "A"); render()
            assertEquals("AB", input().config[SemanticsProperties.EditableText].text)
            state = state.copy(text = "AB"); render()
            edit(""); state = state.copy(text = "A"); render()
            assertEquals("", input().config[SemanticsProperties.EditableText].text)
            state = state.copy(text = ""); render()
            assertEquals(QuickAddIntent.EditText(""), intents.last())
        } finally { scene.close() }
    }

    @Test fun compactHeightKeepsInputAndSubmitVisible() {
        val state = QuickAddUiState(text = "Текст", chips = chips, message = "Подсказка")
        val scene = ImageComposeScene(width = 320, height = 320, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { QuickAddSheet(state, {}) }
        }
        try {
            repeat(20) { scene.render(it * 16_000_000L) }
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val input = all.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Текст задачи") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            val submit = all.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Добавить") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertTrue(input.boundsInRoot.top >= 0f && input.boundsInRoot.bottom <= 320f)
            assertTrue(submit.boundsInRoot.top >= 0f && submit.boundsInRoot.bottom <= 320f)
        } finally { scene.close() }
    }

    @Test fun createdCardHasUndoAction() {
        val intents = mutableListOf<QuickAddIntent>()
        val state = QuickAddUiState(result = QuickAddResult("Добавлено", "Входящие", 7))
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { QuickAddSheet(state, intents::add) }
        }
        try {
            repeat(10) { scene.render(it * 16_000_000L) }
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val undo = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Отменить" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(undo.config[SemanticsActions.OnClick].action)()
            assertEquals(QuickAddIntent.Undo(7), intents.last())
        } finally { scene.close() }
    }
}

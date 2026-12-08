package app.assister.inbox.ui.mobile

import app.assister.inbox.ui.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.inbox.api.InboxCardItem
import kotlinx.collections.immutable.toPersistentList
import app.assister.inbox.ui.preview.previewInbox
import app.assister.inbox.ui.preview.previewInboxTriage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class InboxScreenTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun listAndTriageEmitPhoneActions() {
        val intents = mutableListOf<InboxIntent>()
        val scene = ImageComposeScene(width = 320, height = 1400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { InboxScreen(previewInbox.copy(triage = previewInboxTriage), intents::add, {}) }
        }
        try {
            var time = 0L
            fun render() { repeat(20) { time += 16_000_000; scene.render(time) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun clickText(value: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == value } == true }
                val button = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
                requireNotNull(button.config[SemanticsActions.OnClick].action)(); render()
            }
            fun field(description: String) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-inbox-triage.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            requireNotNull(field("Новая задача во входящие").config[SemanticsActions.SetText].action)(AnnotatedString("Новая задача")); render()
            assertEquals(InboxIntent.EditDraft("Новая задача"), intents.last())
            clickText("Дом"); assertEquals(InboxIntent.ChooseProject("home"), intents.last())
            clickText("Следующая неделя"); assertEquals(InboxIntent.ChooseColumn("next"), intents.last())
            val deadline = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Дедлайн") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertTrue(deadline.config.getOrNull(SemanticsActions.SetText) == null)
            requireNotNull(deadline.config[SemanticsActions.OnClick].action)(); render()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Дата дедлайна" } == true })
            clickText("Отмена")
            clickText("Оставить"); assertEquals(InboxIntent.KeepInInbox, intents.last())
            clickText("Переместить"); assertEquals(InboxIntent.MoveToProject, intents.last())
            val checkbox = all().first { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
            assertTrue(checkbox.boundsInRoot.width >= 48f && checkbox.boundsInRoot.height >= 48f)
            scene.sendPointerEvent(PointerEventType.Press, checkbox.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, checkbox.boundsInRoot.center, buttons = PointerButtons()); render()
            assertEquals(InboxIntent.SetDone("book", false), intents.last())
        } finally { scene.close() }
    }

    @Test fun selectedSearchResultIsScrolledIntoView() {
        val cards = (0 until 30).map { InboxCardItem("id$it", "Task $it", "ручной ввод", false) }.toPersistentList()
        val state = InboxUiState(loading = false, openCount = 30, cards = cards, selectedCardId = "id29")
        val scene = ImageComposeScene(width = 320, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { InboxScreen(state, {}, {}) }
        }
        try {
            repeat(30) { scene.render(it * 16_000_000L) }
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Task 29" } == true && it.boundsInRoot.top in 0f..600f })
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Selected) == true })
        } finally { scene.close() }
    }

    @Test fun selectedResultRemainsVisibleWithAnotherTriageOpen() {
        val cards = (0 until 30).map { InboxCardItem("id$it", "Task $it", "ручной ввод", false) }.toPersistentList()
        val state = InboxUiState(loading = false, openCount = 30, cards = cards, selectedCardId = "id29", triage = previewInboxTriage.copy(cardId = "id0"))
        val scene = ImageComposeScene(width = 320, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { InboxScreen(state, {}, {}) }
        }
        try {
            repeat(30) { scene.render(it * 16_000_000L) }
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Task 29" } == true && it.boundsInRoot.top in 0f..600f })
        } finally { scene.close() }
    }

    @Test fun destinationErrorCanBeRetried() {
        val intents = mutableListOf<InboxIntent>()
        val scene = ImageComposeScene(width = 320, height = 1400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                InboxScreen(previewInbox.copy(triage = previewInboxTriage.copy(destinationsFailed = true, deadlineInvalid = true, canMove = false)), intents::add, {})
            }
        }
        try {
            scene.render()
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val texts = all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(texts.contains("Выберите дату в календаре."))
            assertTrue(texts.contains("Не удалось загрузить проект или колонки"))
            val retryText = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.contains("Повторить") } == true }
            val retry = all.first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(retryText.boundsInRoot.center) }
            requireNotNull(retry.config[SemanticsActions.OnClick].action)()
            assertEquals(InboxIntent.RetryDestinations, intents.last())
        } finally { scene.close() }
    }

    @Test fun emptyStateIsVisible() {
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { InboxScreen(InboxUiState(loading = false, openCount = 0), {}, {}) }
        }
        try {
            scene.render()
            val texts = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(texts.contains("Во входящих пока нет задач"))
        } finally { scene.close() }
    }
}

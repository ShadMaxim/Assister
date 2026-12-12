package app.assister.week.ui.mobile

import app.assister.week.ui.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.ProjectColor
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.*
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class MyWeekScreenTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    private val summary = MyWeekSummaryItem("НЕДЕЛЯ 49", "30 ноября – 6 декабря", persistentListOf(
        MyWeekStat("2", "открыто"), MyWeekStat("1", "выполнено"), MyWeekStat("1", "перенесены")),
        forecast = MyWeekForecastItem("ЗАКРЫТИЕ", "Через 4 дня", persistentListOf("1 → архив")))
    private val first = MyWeekCardItem("a", "one", "Первая карточка с длинным названием для узкого экрана", false, carryCount = 1)
    private val second = MyWeekCardItem("b", "one", "Вторая карточка", false, isOverdue = true)
    private val groups = persistentListOf(MyWeekGroupItem("one", "Очень длинное название проекта для узкого экрана", ProjectColor.Blue, "1/3", persistentListOf(first, second), hiddenDone = 1),
        MyWeekGroupItem("two", "Дом", ProjectColor.Pink, "0/1", persistentListOf(MyWeekCardItem("c", "two", "Третья карточка", false))))

    @Test fun rendersNarrowOrderedGroupsAndEmitsActions() {
        val intents = mutableListOf<MyWeekIntent>()
        val state = MyWeekUiState.Content("W49 · 30.11–06.12", true, groups, summary = summary, overdueCount = 1)
        val scene = ImageComposeScene(width = 320, height = 750, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { MyWeekScreen(state, intents::add) }
        }
        try {
            var frame = 0L
            fun render() { repeat(20) { frame += 16_000_000; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun text(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            fun clickText(value: String) {
                val node = all().first { text(it).contains(value) }
                val target = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
                requireNotNull(target.config[SemanticsActions.OnClick].action)(); render()
            }
            render()
            val file = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(file, "android-my-week.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val texts = all().map(::text)
            assertTrue(texts.indexOfFirst { it.contains("Первая карточка") } < texts.indexOfFirst { it.contains("Вторая карточка") })
            assertTrue(texts.any { it == "просрочено" } && texts.any { it.contains("+ 1 выполнено") })
            clickText("ОЧЕНЬ ДЛИННОЕ НАЗВАНИЕ"); assertEquals(MyWeekIntent.ToggleProject("one"), intents.last())
            clickText("Вторая карточка"); assertEquals(MyWeekIntent.OpenCard("b"), intents.last())
            val checkbox = all().first { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
            assertTrue(checkbox.boundsInRoot.width >= 48f && checkbox.boundsInRoot.height >= 48f)
            scene.sendPointerEvent(PointerEventType.Press, checkbox.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, checkbox.boundsInRoot.center, buttons = PointerButtons())
            render()
            assertEquals(MyWeekIntent.SetCardDone("a", true), intents.last())
            clickText("+ 1 выполнено"); assertEquals(MyWeekIntent.ToggleDone("one"), intents.last())
            clickText("Прогноз закрытия"); assertTrue(all().any { text(it).contains("1 → архив") })
        } finally { scene.close() }
    }

    @Test fun emptyWeekShowsMessage() {
        val state = MyWeekUiState.Content("W49", false, persistentListOf(), summary = summary)
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { MyWeekScreen(state, {}) }
        }
        try {
            scene.render()
            val texts = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(texts.contains("На этой неделе пока нет карточек"))
        } finally { scene.close() }
    }

    @Test fun fridayReviewFitsPhoneAndEmitsDeferAction() {
        val card = MyWeekCardItem("repeat", "one", "Подготовить продолжение задачи", false, carryCount = 2)
        val review = FridayReviewItem(persistentListOf(FridayReviewGroupItem(
            "one", "Работа", ProjectColor.Blue, persistentListOf(card),
        )))
        val state = MyWeekUiState.Content("W49", false, persistentListOf(MyWeekGroupItem("one", "Работа", ProjectColor.Blue, "0/1", persistentListOf(card))), summary = summary, fridayReview = review)
        val intents = mutableListOf<MyWeekIntent>()
        val scene = ImageComposeScene(width = 360, height = 800, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { MyWeekScreen(state, intents::add) }
        }
        try {
            repeat(20) { scene.render((it + 1L) * 16_000_000) }
            val image = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val output = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(output, "android-my-week-friday-review.png").writeBytes(image.bytes)
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun nodeText(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            assertTrue(all.any { nodeText(it) == "ПЯТНИЧНЫЙ ОБЗОР" })
            assertEquals(1, all.count { nodeText(it) == card.title })
            assertTrue(all.any { nodeText(it).contains("Переносили 2 раза") })
            val label = all.first { nodeText(it) == "Отложить" }
            val button = all.first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(label.boundsInRoot.center) }
            assertTrue(button.boundsInRoot.height >= 48f)
            requireNotNull(button.config[SemanticsActions.OnClick].action)()
            assertEquals(MyWeekIntent.DeferReviewCard("repeat"), intents.single())
        } finally { scene.close() }
    }
}

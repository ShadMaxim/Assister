package app.assister.week.ui.desktop

import app.assister.week.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.ProjectColor
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.FridayReviewGroupItem
import app.assister.week.api.FridayReviewItem
import app.assister.week.api.MyWeekGroupItem
import app.assister.week.api.MyWeekIntent
import app.assister.week.api.MyWeekProjectBar
import app.assister.week.api.MyWeekStat
import app.assister.week.api.MyWeekSummaryItem
import app.assister.week.api.MyWeekPlanItem
import app.assister.week.api.MyWeekPlanProjectItem
import app.assister.week.api.MyWeekUiState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class MyWeekRenderTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    private val summary = MyWeekSummaryItem("НЕДЕЛЯ 49", "30 ноября – 6 декабря",
        persistentListOf(MyWeekStat("3", "открыто"), MyWeekStat("2", "выполнено"), MyWeekStat("1", "перенесены")),
        persistentListOf(MyWeekProjectBar("Дом", ProjectColor.Pink, "2/2", 1f), MyWeekProjectBar("Работа", ProjectColor.Blue, "1/4", 0.25f)),
        app.assister.week.api.MyWeekForecastItem("ЗАКРЫТИЕ · ПН 07.12 00:00 · EUROPE/MINSK", "Через 4 д 6 ч. Если ничего не менять:",
            persistentListOf("3 выполненные → архив W49", "3 открытые → W50, ↻+1", "0 из «Следующей» → W50")),
        weeklyPlan = MyWeekPlanItem(8, 3, persistentListOf(MyWeekPlanProjectItem("Дом", ProjectColor.Pink, 1), MyWeekPlanProjectItem("Работа", ProjectColor.Blue, 2))))

    private fun render(name: String, state: MyWeekUiState, height: Int = 700, onIntent: (MyWeekIntent) -> Unit = {}): List<String> {
        val scene = ImageComposeScene(width = 1100, height = height, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { MyWeekScreen(state, onIntent, Modifier.fillMaxSize()) }
        }
        try {
            val data = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "$name.png").writeBytes(data.bytes)
            return scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
        } finally { scene.close() }
    }

    @Test fun rendersWeekEmptyCompletedGroupAndLongList() {
        val home = MyWeekGroupItem("home", "Дом", ProjectColor.Pink, "2/2", persistentListOf(), hiddenDone = 2)
        val work = MyWeekGroupItem("work", "Работа", ProjectColor.Blue, "1/4", persistentListOf(
            MyWeekCardItem("w1", "work", "Обновить экран поиска", false, "01.12.2026", isOverdue = true, checklistDone = 1, checklistTotal = 3, carryCount = 2),
            MyWeekCardItem("w2", "work", "Ревью MR по аналитике", false, commentCount = 4),
            MyWeekCardItem("w3", "work", "Сравнить Room и SQLDelight на трёх платформах с длинным заголовком, который переносится", false),
        ), hiddenDone = 1)
        val content = MyWeekUiState.Content("W49 · 30.11–06.12 · все проекты · 3 открыто", true, persistentListOf(home, work), "w1", summary)
        val texts = render("my-week", content)
        assertTrue("↵ открыть в проекте" in texts)
        assertTrue("+ 2 выполнено" in texts && "+ 1 выполнено" in texts)
        assertTrue("ПО ПРОЕКТАМ" in texts && "ПЛАН НЕДЕЛИ" in texts && "3 из 8 открытых" in texts && "НЕДЕЛЯ 49" in texts)
        assertTrue("ЗАКРЫТИЕ · ПН 07.12 00:00 · EUROPE/MINSK" in texts && "0 из «Следующей» → W50" in texts)

        val empty = render("my-week-empty", MyWeekUiState.Content("W49 · 30.11–06.12 · все проекты · 0 открыто", false, persistentListOf(),
            summary = MyWeekSummaryItem("НЕДЕЛЯ 49", "30 ноября – 6 декабря")))
        assertTrue("На этой неделе пока нет карточек" in empty)

        val many = (1..18).map { MyWeekCardItem("l$it", "work", "Задача $it", it % 4 == 0, if (it % 3 == 0) "0$it.12.2026".takeLast(10) else null, carryCount = it % 2) }
        render("my-week-long", MyWeekUiState.Content("W49 · 30.11–06.12 · все проекты · 14 открыто", false,
            persistentListOf(work.copy(cards = many.toPersistentList(), progress = "4/18", hiddenDone = 0)), summary = summary), height = 900)
    }

    @Test fun clickOnRowOpensCardAndCheckboxSetsStatus() {
        val intents = mutableListOf<MyWeekIntent>()
        val group = MyWeekGroupItem("work", "Работа", ProjectColor.Blue, "0/1", persistentListOf(MyWeekCardItem("w1", "work", "Карточка", false)))
        val state = MyWeekUiState.Content("W49", false, persistentListOf(group), summary = summary)
        val scene = ImageComposeScene(width = 1100, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { MyWeekScreen(state, { intents += it }, Modifier.fillMaxSize()) }
        }
        try {
            scene.render()
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun hasText(node: SemanticsNode, text: String) = nodes(node).any { child ->
                child.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
            val row = all.first { it.config.getOrNull(SemanticsActions.OnClick) != null && hasText(it, "Карточка") && it.config.getOrNull(SemanticsProperties.ToggleableState) == null }
            requireNotNull(row.config[SemanticsActions.OnClick].action)()
            val checkbox = all.first { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
            requireNotNull(checkbox.config[SemanticsActions.OnClick].action)()
            assertEquals(listOf(MyWeekIntent.OpenCard("w1"), MyWeekIntent.SetCardDone("w1", true)), intents)
        } finally { scene.close() }
    }

    @Test fun fridayReviewExplainsRepeatedCarryAndOffersExplicitActions() {
        val repeated = MyWeekCardItem("repeat", "work", "Сверить список требований", false, carryCount = 3)
        val review = FridayReviewItem(persistentListOf(FridayReviewGroupItem(
            "work", "Работа", ProjectColor.Blue, persistentListOf(
                MyWeekCardItem("done", "work", "Подготовить отчёт", true),
                repeated,
            ),
        )))
        val state = MyWeekUiState.Content(
            "W49", false, persistentListOf(MyWeekGroupItem("work", "Работа", ProjectColor.Blue, "1/2", persistentListOf(repeated))), summary = summary, fridayReview = review,
        )
        val intents = mutableListOf<MyWeekIntent>()
        val scene = ImageComposeScene(width = 1100, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { MyWeekScreen(state, { intents += it }, Modifier.fillMaxSize()) }
        }
        try {
            val image = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val output = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(output, "my-week-friday-review.png").writeBytes(image.bytes)
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun nodeWithText(text: String) = all.first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
            }
            assertTrue(all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.any { it.text == "ПЯТНИЧНЫЙ ОБЗОР" })
            assertTrue(all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.any { it.text.contains("Выполнено: 1 · Осталось: 1") })
            assertTrue(all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.any { it.text == "Переносили 3 раза — стоит пересмотреть план." })
            val defer = nodeWithText("Отложить")
            requireNotNull(defer.config[SemanticsActions.OnClick].action)()
            assertEquals(MyWeekIntent.DeferReviewCard("repeat"), intents.single())
        } finally { scene.close() }
    }
}

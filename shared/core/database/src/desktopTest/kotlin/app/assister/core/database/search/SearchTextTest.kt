package app.assister.core.database.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchTextTest {
    @Test fun wordFormsShareStem() {
        val groups = listOf(
            listOf("задача", "задачи", "задачу", "задачей", "задачами", "задач"),
            listOf("проект", "проекты", "проекта", "проектов", "проектами"),
            listOf("встреча", "встречи", "встречу", "встречей"),
            listOf("купить", "купил", "купила"),
            listOf("новый", "новая", "новые", "нового"),
            listOf("ёлка", "елки", "ёлку"),
        )
        for (forms in groups) assertEquals(1, forms.map { SearchText.terms(it) }.distinct().size, "$forms → ${forms.map { SearchText.terms(it) }}")
        assertEquals("задач", SearchText.terms("Задача"))
    }

    @Test fun shortAndLatinWordsStayWhole() {
        assertEquals("ми ai android 2026", SearchText.terms("Ми, AI — Android 2026"))
        assertEquals("ios", SearchText.terms("iOS"))
    }

    @Test fun highlightsPrefixesInTheOriginalTitle() {
        val title = "Задачи — Ёлка и Android"
        val prefixes = SearchText.terms("задача елки andr зад").split(' ')
        assertEquals(listOf("Задач", "Ёлк", "Andr"), SearchText.titleMatches(title, prefixes).map(title::substring))
        assertEquals(emptyList(), SearchText.titleMatches("Авторизация", listOf("ризац")))
    }

    @Test fun matchQueryUsesPrefixesAndDropsSyntax() {
        assertEquals("задач* android*", SearchText.matchQuery("задачи \"Android\""))
        assertEquals("or* near*", SearchText.matchQuery("OR NEAR*"))
        assertNull(SearchText.matchQuery("  \"*()  "))
    }
}

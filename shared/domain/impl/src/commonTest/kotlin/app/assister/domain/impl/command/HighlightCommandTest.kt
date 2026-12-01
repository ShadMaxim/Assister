package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandToken
import app.assister.domain.api.command.CommandTokenKind
import kotlin.test.Test
import kotlin.test.assertEquals

class HighlightCommandTest {
    private val highlight = DefaultHighlightCommandUseCase()

    @Test
    fun marksProjectAndDeadlineWithoutTrailingSpaces() {
        val text = "Купить батарейки для мыши #Дом до пятницы"
        assertEquals(
            listOf(
                CommandToken(CommandTokenKind.Project, text.indexOf("#"), text.indexOf(" до")),
                CommandToken(CommandTokenKind.Date, text.indexOf("до"), text.length),
            ),
            highlight(text),
        )
    }

    @Test
    fun marksPlannedWeekAndIgnoresPlainTextAndUnclosedQuotes() {
        val text = "Позвонить #Дом на следующую неделю."
        val tokens = highlight(text)
        assertEquals("на следующую неделю", text.substring(tokens.last().start, tokens.last().end))
        assertEquals(emptyList(), highlight("Проверить API до обновления"))
        assertEquals(emptyList(), highlight("Задача #«Дом до пятницы"))
    }
}

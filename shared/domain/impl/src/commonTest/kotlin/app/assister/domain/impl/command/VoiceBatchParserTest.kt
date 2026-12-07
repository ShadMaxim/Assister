package app.assister.domain.impl.command

import app.assister.domain.api.command.VoiceBatchParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoiceBatchParserTest {
    private val parser = VoiceBatchParser(DefaultParseCommandUseCase())

    @Test
    fun splitsSentencesAndKeepsPunctuationInsideQuotes() {
        assertEquals(
            listOf("Добавь купить молоко", "Добавь \"Отчёт. финал\"", "Добавь проверить оплату"),
            parser.split("Добавь купить молоко. Добавь \"Отчёт. финал\"; Добавь проверить оплату"),
        )
    }

    @Test
    fun parsesOnlyAddCardRowsAndMarksOtherCommands() {
        val rows = parser.parse("Добавь купить молоко. Отметь выполненной релиз. шум")
        assertEquals(3, rows.size)
        assertEquals("Купить молоко", rows[0].draft?.title)
        assertNull(rows[1].draft)
        assertEquals("Поддерживается только добавление карточек", rows[1].error)
        assertEquals("Не удалось разобрать строку", rows[2].error)
    }
}

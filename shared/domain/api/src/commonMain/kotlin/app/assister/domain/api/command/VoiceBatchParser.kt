package app.assister.domain.api.command

/** Разбирает одну запись на предложения вне кавычек и оставляет только add-card строки. */
class VoiceBatchParser(private val parse: ParseCommandUseCase) {
    fun split(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var closing: Char? = null
        text.forEach { char ->
            if (closing != null) {
                current.append(char)
                if (char == closing) closing = null
            } else {
                when {
                    char == '"' || char == '«' || char == '“' -> {
                        closing = when (char) { '«' -> '»'; '“' -> '”'; else -> '"' }
                        current.append(char)
                    }
                    char == '.' || char == '!' || char == '?' || char == ';' || char == '\n' -> {
                        current.toString().trim().takeIf(String::isNotEmpty)?.let(result::add)
                        current.clear()
                    }
                    else -> current.append(char)
                }
            }
        }
        current.toString().trim().takeIf(String::isNotEmpty)?.let(result::add)
        return result
    }

    fun parse(text: String): List<VoiceBatchRow> = split(text).mapIndexed { index, sentence ->
        when (val result = parse(sentence, CommandInputMode.Explicit)) {
            is CommandParseResult.Parsed -> when (val draft = result.draft) {
                is CommandDraft.AddCard -> VoiceBatchRow(index, sentence, draft)
                else -> VoiceBatchRow(index, sentence, null, error = "Поддерживается только добавление карточек")
            }
            is CommandParseResult.Incomplete -> VoiceBatchRow(index, sentence, null, error = "Не указан заголовок карточки")
            else -> VoiceBatchRow(index, sentence, null, error = "Не удалось разобрать строку")
        }
    }
}

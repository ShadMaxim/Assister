package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandToken
import app.assister.domain.api.command.CommandTokenKind
import app.assister.domain.api.command.HighlightCommandUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

/** Подсвечивает `#проект`, «на … неделю» и «до …» теми же маркерами, что использует парсер. */
@ContributesBinding(AppScope::class)
class DefaultHighlightCommandUseCase : HighlightCommandUseCase {
    override fun invoke(text: String): List<CommandToken> {
        val masked = maskQuotes(text) ?: return emptyList()
        val markers = argumentMarker.findAll(masked).toList()
        return markers.mapIndexedNotNull { index, marker ->
            val kind = when {
                marker.groups["project"] != null -> CommandTokenKind.Project
                marker.groups["column"] != null -> return@mapIndexedNotNull null
                else -> CommandTokenKind.Date
            }
            val start = marker.range.first
            val isWeek = marker.groups["week"] != null
            val limit = if (isWeek) marker.range.last + 1 else markers.getOrNull(index + 1)?.range?.first ?: text.length
            var end = limit
            while (end > start && (text[end - 1].isWhitespace() || text[end - 1] in ".,;!?")) end--
            if (end <= start) null else CommandToken(kind, start, end)
        }
    }
}

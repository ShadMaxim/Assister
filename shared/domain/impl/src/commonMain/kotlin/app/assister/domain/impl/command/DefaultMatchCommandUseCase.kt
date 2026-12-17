package app.assister.domain.impl.command

import app.assister.domain.api.command.*
import app.assister.domain.api.model.*
import app.assister.domain.api.repository.BoardRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.first

@ContributesBinding(AppScope::class)
class DefaultMatchCommandUseCase(private val repository: BoardRepository) : MatchCommandUseCase {
    override suspend fun invoke(draft: CommandDraft, activeProjectId: ProjectId?): MatchedCommand {
        if (draft is CommandDraft.CreateProject) {
            return MatchedCommand(draft, CommandMatches.NotRequested, CommandMatches.NotRequested, CommandMatches.NotRequested)
        }
        val projects = repository.observeProjects().first().filter { it.archivedAt == null }
        val explicit = draft.project
        val possible = draft.possibleProject
        val possibleMatches = possible?.let { name -> projectMatches(name.name, projects) }.orEmpty()
        val usePossible = explicit == null && possibleMatches.isNotEmpty()
        val query = explicit ?: possible?.name?.takeIf { usePossible }
        val projectCandidates = if (query != null) projectMatches(query, projects) else emptyList()
        val matchedProjects: CommandMatches<ProjectCandidate> = when {
            query != null -> projectCandidates.asMatches(query)
            activeProjectId != null -> projects.filter { it.id == activeProjectId }
                .map { ProjectCandidate(it.id, it.name, CommandMatchRank.Exact) }.asMatches("")
            else -> CommandMatches.NotRequested
        }
        val effectiveDraft = if (usePossible) draft.withTitle(possible!!.titleWithoutProject) else draft
        val scoped = when (matchedProjects) {
            is CommandMatches.Found -> matchedProjects.candidates.map { it.id }.toSet()
            is CommandMatches.NoMatch -> emptySet()
            CommandMatches.NotRequested -> projects.map { it.id }.toSet()
        }
        val boards = projects.filter { it.id in scoped }.mapNotNull { repository.observeBoard(it.id).first() }
        val columnQuery = when (effectiveDraft) {
            is CommandDraft.AddCard -> effectiveDraft.column
            is CommandDraft.CompleteCard -> effectiveDraft.column
            is CommandDraft.CreateColumn, is CommandDraft.CreateProject -> null
        }
        val columnCandidates = if (columnQuery != null) boards.flatMap { board ->
            board.columns.mapNotNull { column -> rank(columnQuery, column.title)?.let {
                ColumnCandidate(column.id, board.project.id, column.title, it)
            } }
        }.sortedBy { it.rank } else emptyList()
        val columns: CommandMatches<ColumnCandidate> = columnQuery?.let { columnCandidates.asMatches(it) } ?: CommandMatches.NotRequested
        val cards: CommandMatches<CardCandidate> = if (effectiveDraft is CommandDraft.CompleteCard && effectiveDraft.title != null) {
            val cardQuery = effectiveDraft.title!!
            val columnIds = columnCandidates.map { it.id }.toSet()
            val candidates = boards.flatMap { board -> board.columns.filter { columnQuery == null || it.id in columnIds }.flatMap { column ->
                column.cards.mapNotNull { card -> rank(cardQuery, card.title)?.let {
                    CardCandidate(card.id, card.title, board.project.id, board.project.name, column.id, column.title, it)
                } }
            } }.toMutableList()
            if (matchedProjects == CommandMatches.NotRequested && columnQuery == null) {
                repository.observeInbox().first().forEach { card -> rank(cardQuery, card.title)?.let {
                    candidates.add(CardCandidate(card.id, card.title, null, null, null, null, it))
                } }
            }
            candidates.sortedBy { it.rank }.asMatches(cardQuery)
        } else CommandMatches.NotRequested
        return MatchedCommand(effectiveDraft, matchedProjects, columns, cards)
    }
}

private fun projectMatches(query: String, projects: List<Project>) = projects.mapNotNull { project ->
    rank(query, project.name)?.let { ProjectCandidate(project.id, project.name, it) }
}.sortedBy { it.rank }

private fun <T> List<T>.asMatches(query: String): CommandMatches<T> =
    if (isEmpty()) CommandMatches.NoMatch(query) else CommandMatches.Found(this)

private fun CommandDraft.withTitle(title: String): CommandDraft = when (this) {
    is CommandDraft.AddCard -> copy(title = title)
    is CommandDraft.CompleteCard -> copy(title = title)
    is CommandDraft.CreateProject -> copy(title = title)
    is CommandDraft.CreateColumn -> copy(title = title)
}

/** Сравниваем целые слова: непохожие технические названия не становятся совпадениями по подстроке. */
internal fun rank(query: String, title: String): CommandMatchRank? {
    val q = tokens(query)
    val t = tokens(title)
    if (q.isEmpty() || q.size != t.size) return null
    if (q == t) return CommandMatchRank.Exact
    return if (q.zip(t).all { (a, b) -> forms(a).intersect(forms(b)).isNotEmpty() }) CommandMatchRank.Normalized else null
}

private fun tokens(value: String) = value.lowercase().replace('ё', 'е').split(Regex("[^a-zа-я0-9]+")) .filter { it.isNotEmpty() }

private fun forms(word: String): Set<String> {
    val result = mutableSetOf(word)
    val aliases = mapOf("андроид" to "android", "ассистер" to "assister", "десктоп" to "desktop", "бэкенд" to "backend", "бекенд" to "backend")
    val endings = listOf("ами", "ями", "ого", "ему", "ому", "ах", "ях", "ов", "ев", "ом", "ем", "ой", "ей", "ы", "и", "а", "я", "е", "у", "ю")
    val variants = mutableSetOf(word)
    endings.forEach { ending -> if (word.length - ending.length >= 4 && word.endsWith(ending)) variants.add(word.dropLast(ending.length)) }
    variants.forEach { variant ->
        result.add(variant)
        aliases[variant]?.let(result::add)
        if (variant.any { it in 'а'..'я' }) result.add(transliterate(variant))
    }
    return result
}

private fun transliterate(word: String): String = buildString {
    val letters = mapOf('а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya")
    word.forEach { append(letters[it] ?: it.toString()) }
}

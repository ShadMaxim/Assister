package app.assister.quickadd.ui.preview

import app.assister.quickadd.api.QuickAddCandidate
import app.assister.quickadd.api.QuickAddChip
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddOption
import app.assister.quickadd.api.QuickAddResult
import app.assister.quickadd.api.QuickAddToken
import app.assister.quickadd.api.QuickAddTokenKind
import app.assister.quickadd.api.QuickAddUiState
import kotlinx.collections.immutable.persistentListOf

private const val previewQuickAddText = "Купить батарейки для мыши #Дом до пятницы"

val previewQuickAddProjectChip = QuickAddChip(
    kind = QuickAddChipKind.Project,
    key = "проект",
    value = "Дом",
    options = persistentListOf(QuickAddOption(null, "Входящие", false), QuickAddOption("home", "Дом", true), QuickAddOption("android", "Android", false)),
)
val previewQuickAddColumnChip = QuickAddChip(
    kind = QuickAddChipKind.Column,
    key = "колонка",
    value = "Текущая неделя",
    options = persistentListOf(QuickAddOption("current", "Текущая неделя", true), QuickAddOption("next", "Следующая неделя", false)),
)
val previewQuickAddDeadlineChip = QuickAddChip(QuickAddChipKind.Deadline, "дедлайн", "пт 04.12", draft = "пятница")

val previewQuickAddChips = persistentListOf(previewQuickAddProjectChip, previewQuickAddColumnChip, previewQuickAddDeadlineChip)

val previewQuickAddEmpty = QuickAddUiState(
    chips = previewQuickAddChips,
    message = "Без проекта задача уйдёт во «Входящие». По умолчанию — активный проект и текущая неделя.",
)

val previewQuickAdd = previewQuickAddEmpty.copy(
    text = previewQuickAddText,
    tokens = persistentListOf(
        QuickAddToken(QuickAddTokenKind.Project, previewQuickAddText.indexOf('#'), previewQuickAddText.indexOf(" до")),
        QuickAddToken(QuickAddTokenKind.Date, previewQuickAddText.indexOf("до"), previewQuickAddText.length),
    ),
)

val previewQuickAddCandidates = QuickAddUiState(
    text = "Отметь выполненной релиз",
    candidates = persistentListOf(
        QuickAddCandidate("release", "Подготовить релиз Compose", "Android · Текущая неделя"),
        QuickAddCandidate("release-win", "Подготовить релиз для Windows", "Android · Позже"),
    ),
)

val previewQuickAddResult = QuickAddResult("Карточка добавлена", "Дом · Текущая неделя", undoId = 1)

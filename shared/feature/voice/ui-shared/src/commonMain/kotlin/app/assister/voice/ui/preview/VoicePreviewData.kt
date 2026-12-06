package app.assister.voice.ui.preview

import app.assister.voice.api.VoiceCandidate
import app.assister.voice.api.VoiceField
import app.assister.voice.api.VoiceStage
import app.assister.voice.api.VoiceToken
import app.assister.voice.api.VoiceTokenKind
import app.assister.voice.api.VoiceUiState
import kotlinx.collections.immutable.persistentListOf

private const val previewVoiceText = "Добавь купить батарейки в проект Дом до пятницы"

val previewVoiceChecking = VoiceUiState()

val previewVoiceReady = VoiceUiState(VoiceStage.Ready, "Голосовая команда", "Нажмите «Начать» и скажите команду.")

val previewVoiceRequesting = VoiceUiState(VoiceStage.Requesting, "Запрашиваем доступ к микрофону…")

val previewVoiceListening = VoiceUiState(
    stage = VoiceStage.Listening,
    title = "Слушаю",
    detail = "ru-RU",
    text = previewVoiceText,
    tokens = persistentListOf(
        VoiceToken(VoiceTokenKind.Project, previewVoiceText.indexOf("Дом"), previewVoiceText.indexOf(" до")),
        VoiceToken(VoiceTokenKind.Date, previewVoiceText.indexOf("до"), previewVoiceText.length),
    ),
    fields = persistentListOf(VoiceField("действие", "Добавить карточку"), VoiceField("проект", "Дом"), VoiceField("дедлайн", "пт 04.12")),
)

val previewVoiceFinishing = previewVoiceListening.copy(stage = VoiceStage.Finishing, title = "Распознаю…")

val previewVoiceEditing = previewVoiceListening.copy(stage = VoiceStage.Editing, title = "Проверьте команду", detail = "")

val previewVoiceCandidates = VoiceUiState(
    stage = VoiceStage.Candidates,
    title = "Какую карточку отметить?",
    text = "Отметь релиз выполненным",
    candidates = persistentListOf(
        VoiceCandidate("release", "Подготовить релиз Compose", "Android · Текущая неделя"),
        VoiceCandidate("release-win", "Подготовить релиз для Windows", "Android · Позже"),
    ),
    selectedCandidateId = "release",
)

val previewVoiceSubmitting = previewVoiceEditing.copy(stage = VoiceStage.Submitting, title = "Выполняю…")

val previewVoiceResult = previewVoiceEditing.copy(stage = VoiceStage.Result, title = "Карточка добавлена", detail = "Дом · Текущая неделя", canUndo = true)

val previewVoiceUnavailable = VoiceUiState(
    VoiceStage.Unavailable, "Распознавание недоступно", "Разрешите доступ к микрофону и распознаванию речи в Системных настройках или введите команду текстом.",
)

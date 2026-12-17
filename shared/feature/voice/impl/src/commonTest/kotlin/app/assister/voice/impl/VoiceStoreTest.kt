package app.assister.voice.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.command.*
import app.assister.domain.api.model.*
import app.assister.domain.api.usecase.ArchiveProjectUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.domain.impl.command.DefaultParseCommandUseCase
import app.assister.domain.impl.command.DefaultHighlightCommandUseCase
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import app.assister.core.speech.SpeechCapabilities
import app.assister.core.speech.SpeechMode
import app.assister.core.speech.SpeechModelStatus
import app.assister.core.speech.SpeechPermission
import app.assister.core.speech.SpeechPermissions
import app.assister.core.speech.SpeechRecognizer
import app.assister.core.speech.SpeechSession
import app.assister.core.speech.SpeechState
import app.assister.voice.api.VoiceIntent
import app.assister.voice.api.VoiceStage
import app.assister.voice.impl.VoiceInputUseCase
import app.assister.voice.impl.VoiceStore
import app.assister.voice.impl.VoiceStoreFactory
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceStoreTest {
    private class FakeSpeech : SpeechRecognizer {
        var caps = SpeechCapabilities(true, true, true, SpeechModelStatus.SystemManaged, SpeechPermission.Undetermined, SpeechPermission.Undetermined)
        var permissions = SpeechPermissions(SpeechPermission.Granted, SpeechPermission.Granted)
        var projects = listOf(Project(ProjectId("p"), "Compose"))
        var board: Board? = null
        val archived = mutableListOf<ProjectId>()
        var requests = 0
        val starts = mutableListOf<SpeechMode>()
        val contexts = mutableListOf<List<String>>()
        val speechState = MutableStateFlow<SpeechState>(SpeechState.Starting)
        var stopped = false
        var cancelled = false
        val executions = mutableListOf<CommandExecutionRequest>()
        val confirmed = mutableListOf<CardId>()
        val undone = mutableListOf<Long>()
        var result: CommandExecutionResult = CommandExecutionResult.CardCreated(CardId("created"), "Проект", "Текущая неделя", null, 17)
        var confirmation: CommandCompletionResult = CommandCompletionResult.CandidateUnavailable
        override suspend fun capabilities(locale: String) = caps
        override suspend fun requestPermissions(): SpeechPermissions {
            requests++
            if (permissions.microphone == SpeechPermission.Granted && caps.speechPermission == SpeechPermission.Granted) {
                caps = caps.copy(available = true, microphonePermission = SpeechPermission.Granted)
            }
            return permissions
        }
        override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode, contextualStrings: List<String>): SpeechSession {
            contexts += contextualStrings
            return start(scope, locale, mode)
        }
        override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession {
            starts += mode
            return object : SpeechSession {
                override val state = speechState
                override fun stop() { stopped = true }
                override fun cancel() { cancelled = true }
            }
        }
    }

    @Test fun localModeRequestsOnlyAfterBeginAndTransfersRecognizedText() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = factory(dispatcher, fake).create()
        val labels = mutableListOf<VoiceStore.Label>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.labels.collect { labels += it } }
        try {
            advanceUntilIdle()
            assertEquals(VoiceStage.Ready, store.state.ui.stage)
            assertTrue(store.state.ui.detail.contains("на устройстве"))
            assertEquals(0, fake.requests)
            store.accept(VoiceIntent.Begin); store.accept(VoiceIntent.Begin)
            advanceUntilIdle()
            assertEquals(1, fake.requests)
            assertEquals(listOf(SpeechMode.OnDevice), fake.starts)
            fake.speechState.value = SpeechState.Listening; advanceUntilIdle()
            assertEquals(VoiceStage.Listening, store.state.ui.stage)
            store.accept(VoiceIntent.Stop)
            assertTrue(fake.stopped)
            fake.speechState.value = SpeechState.Success("Купить молоко"); advanceUntilIdle()
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            assertEquals("Купить молоко", store.state.ui.text)
            assertTrue(labels.isEmpty())
            store.accept(VoiceIntent.TextInput)
            assertEquals("Купить молоко", assertIs<VoiceStore.Label.TextInput>(labels.single()).text)
        } finally { collector.cancel(); store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun networkWarningPrecedesPermissionAndOnlyExplicitBeginStartsNetworkMode() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply { caps = caps.copy(onDeviceSupported = false, available = false, speechPermission = SpeechPermission.Granted) }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            assertTrue(store.state.ui.detail.contains("сеть"))
            assertEquals(0, fake.requests)
            assertTrue(fake.starts.isEmpty())
            store.accept(VoiceIntent.Begin); advanceUntilIdle()
            assertEquals(listOf(SpeechMode.NetworkAllowed), fake.starts)
            store.accept(VoiceIntent.Dismiss)
            assertTrue(fake.cancelled)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun refusedPermissionAndUnsupportedLocaleKeepTextInputAvailable() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply {
            caps = caps.copy(available = false, speechPermission = SpeechPermission.Granted)
            permissions = SpeechPermissions(SpeechPermission.Denied, SpeechPermission.Undetermined)
        }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        val labels = mutableListOf<VoiceStore.Label>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.labels.collect { labels += it } }
        try {
            advanceUntilIdle(); store.accept(VoiceIntent.Begin); advanceUntilIdle()
            assertEquals(VoiceStage.Unavailable, store.state.ui.stage)
            assertEquals(1, fake.requests)
            assertTrue(store.state.ui.detail.contains("микрофон"))
            assertTrue(fake.starts.isEmpty())
            store.accept(VoiceIntent.TextInput)
            assertEquals("", assertIs<VoiceStore.Label.TextInput>(labels.single()).text)
        } finally { collector.cancel(); store.dispose() }
        val unsupported = FakeSpeech().apply { caps = caps.copy(localeSupported = false) }
        val next = factory(StandardTestDispatcher(testScheduler), unsupported).create()
        try {
            advanceUntilIdle()
            assertEquals(VoiceStage.Unavailable, next.state.ui.stage)
            next.accept(VoiceIntent.Begin); advanceUntilIdle()
            assertEquals(0, unsupported.requests)
            assertFalse(unsupported.starts.isNotEmpty())
        } finally { next.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun refusedSpeechPermissionStopsBeforeRecording() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply { permissions = SpeechPermissions(SpeechPermission.Granted, SpeechPermission.Denied) }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin)
            advanceUntilIdle()
            assertEquals(VoiceStage.Unavailable, store.state.ui.stage)
            assertTrue(store.state.ui.detail.contains("распознаванию речи"))
            assertTrue(fake.starts.isEmpty())
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun stablePartialStopsAfterTwoSecondsAndCreatesOnlyOnceWithUndo() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Listening; runCurrent()
            fake.speechState.value = SpeechState.Partial("Добавь купить"); runCurrent()
            advanceTimeBy(1_500); runCurrent(); assertFalse(fake.stopped)
            fake.speechState.value = SpeechState.Partial("Добавь купить молоко"); runCurrent()
            advanceTimeBy(1_999); runCurrent(); assertFalse(fake.stopped)
            advanceTimeBy(1); runCurrent(); assertTrue(fake.stopped)
            assertTrue(fake.executions.isEmpty())
            fake.speechState.value = SpeechState.Success("Добавь купить молоко"); runCurrent()
            assertEquals(1, fake.executions.size)
            assertEquals(CardSource.Voice, fake.executions.single().source)
            assertEquals(VoiceStage.Result, store.state.ui.stage)
            assertTrue(store.state.ui.canUndo)
            fake.speechState.value = SpeechState.Partial("Добавь ещё"); runCurrent()
            fake.speechState.value = SpeechState.Success("Добавь купить молоко"); runCurrent()
            store.accept(VoiceIntent.Submit); runCurrent()
            assertEquals(1, fake.executions.size)
            store.accept(VoiceIntent.Undo); runCurrent()
            assertEquals(listOf(17L), fake.undone)
            assertEquals("Отменено", store.state.ui.title)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun editBeforePauseCancelsSessionAndLateFinalDoesNotExecute() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Partial("Добавь задачу"); runCurrent()
            store.accept(VoiceIntent.Edit); runCurrent()
            assertTrue(fake.cancelled)
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            fake.speechState.value = SpeechState.Success("Добавь задачу"); runCurrent()
            advanceTimeBy(3_000); runCurrent()
            assertTrue(fake.executions.isEmpty())
            store.accept(VoiceIntent.EditText("Добавь новую задачу")); runCurrent()
            store.accept(VoiceIntent.Submit); runCurrent()
            assertEquals("Добавь новую задачу", store.state.ui.text)
            assertEquals(1, fake.executions.size)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun unsupportedCommandExplainsHowToCorrectItAndAllowsTypedName() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply { result = CommandExecutionResult.ProjectCreated(ProjectId("new"), "Работа") }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("Удали задачу"); advanceUntilIdle()
            assertTrue(store.state.ui.detail.contains("Неизвестное действие"))
            store.accept(VoiceIntent.EditText("Создай проект"))
            store.accept(VoiceIntent.Submit)
            assertTrue(store.state.ui.namingProject)
            store.accept(VoiceIntent.EditText(" Работа "))
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertEquals(CommandDraft.CreateProject("Работа"), fake.executions.single().draft)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun projectNameCanBeDictatedWithoutRunningItAsACommand() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply { result = CommandExecutionResult.ProjectCreated(ProjectId("new"), "Закрой отчёт") }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("создать новый проект"); advanceUntilIdle()
            assertTrue(store.state.ui.namingProject)
            assertTrue(fake.executions.isEmpty())
            store.accept(VoiceIntent.Submit)
            assertTrue(fake.executions.isEmpty())
            fake.speechState.value = SpeechState.Starting
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("Закрой отчёт"); advanceUntilIdle()
            assertTrue(fake.executions.isEmpty())
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertEquals(CommandDraft.CreateProject("Закрой отчёт"), fake.executions.single().draft)
            assertEquals(VoiceStage.Result, store.state.ui.stage)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun singleInboxTaskIsPreselectedButStillRequiresConfirmation() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val id = CardId("milk")
        val fake = FakeSpeech().apply {
            result = CommandExecutionResult.RequiresConfirmation(listOf(CardCandidate(id, "Купить молоко", null, null, null, null, CommandMatchRank.Exact)))
            confirmation = CommandCompletionResult.Applied(id, null)
        }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("Отметь выполненной купить молоко"); advanceUntilIdle()
            assertEquals(id.value, store.state.ui.selectedCandidateId)
            assertTrue(fake.confirmed.isEmpty())
            store.accept(VoiceIntent.Confirm); advanceUntilIdle()
            assertEquals(listOf(id), fake.confirmed)
            assertEquals(VoiceStage.Result, store.state.ui.stage)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun completionRequiresSelectionAndUnavailableCandidateNeverChangesAnother() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val first = CardCandidate(CardId("1"), "Проверить", ProjectId("p"), "Проект", ColumnId("a"), "Текущая", CommandMatchRank.Exact)
        val second = first.copy(id = CardId("2"), columnTitle = "Позже")
        fake.result = CommandExecutionResult.RequiresConfirmation(listOf(first, second))
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Partial("Отметь выполненной проверить"); runCurrent()
            advanceTimeBy(2_000); runCurrent()
            fake.speechState.value = SpeechState.Success("Отметь выполненной проверить"); runCurrent()
            assertEquals(VoiceStage.Candidates, store.state.ui.stage)
            store.accept(VoiceIntent.Confirm); runCurrent()
            assertTrue(fake.confirmed.isEmpty())
            store.accept(VoiceIntent.SelectCandidate("1")); store.accept(VoiceIntent.Confirm); runCurrent()
            assertEquals(listOf(CardId("1")), fake.confirmed)
            assertEquals(listOf("2"), store.state.ui.candidates.map { it.id })
            assertEquals(null, store.state.ui.selectedCandidateId)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun archiveRequiresExplicitConfirmationAndCountsAllBoardCards() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val project = fake.projects.single()
        fake.board = Board(project, listOf(BoardColumn(ColumnId("current"), "Неделя", ColumnKind.CurrentWeek,
            listOf(Card(CardId("1"), "Открытая", false), Card(CardId("2"), "Готовая", true)))))
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("Удали проект compose"); advanceUntilIdle()
            assertEquals(VoiceStage.ArchiveConfirmation, store.state.ui.stage)
            assertTrue(store.state.ui.detail.contains("Compose"))
            assertTrue(store.state.ui.detail.contains("2"))
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertTrue(fake.archived.isEmpty())
            store.accept(VoiceIntent.Confirm); store.accept(VoiceIntent.Confirm); advanceUntilIdle()
            assertEquals(listOf(project.id), fake.archived)
            assertEquals(VoiceStage.Result, store.state.ui.stage)
            assertTrue(fake.executions.isEmpty())
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun archiveRejectsMissingAmbiguousOrChangedProjectsAndSupportsDismissal() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val project = fake.projects.single()
        fake.board = Board(project, emptyList())
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("Удали проект"); advanceUntilIdle()
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            store.accept(VoiceIntent.EditText("Удали проект Марс"))
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertTrue(store.state.ui.detail.contains("не найден"))
            fake.projects += project.copy(id = ProjectId("other"))
            store.accept(VoiceIntent.EditText("Перемести проект Compose в архив"))
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertTrue(store.state.ui.detail.contains("несколько"))
            fake.projects = listOf(project)
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertEquals(VoiceStage.ArchiveConfirmation, store.state.ui.stage)
            fake.projects = listOf(project.copy(id = ProjectId("replacement")))
            fake.board = Board(fake.projects.single(), emptyList())
            store.accept(VoiceIntent.Confirm); advanceUntilIdle()
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertEquals(VoiceStage.ArchiveConfirmation, store.state.ui.stage)
            store.accept(VoiceIntent.Dismiss); advanceUntilIdle()
            assertTrue(fake.archived.isEmpty())
            assertTrue(fake.executions.isEmpty())
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun nextCommandAfterNamingProjectStartsWithCleanState() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply { result = CommandExecutionResult.ProjectCreated(ProjectId("home"), "Дом") }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("Создай проект"); advanceUntilIdle()
            store.accept(VoiceIntent.EditText("Дом"))
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertEquals(VoiceStage.Result, store.state.ui.stage)
            fake.speechState.value = SpeechState.Listening
            store.accept(VoiceIntent.Begin); runCurrent()
            assertEquals(VoiceStage.Listening, store.state.ui.stage)
            assertFalse(store.state.ui.namingProject)
            assertEquals("", store.state.ui.text)
            assertEquals(1, fake.executions.size)
            fake.result = CommandExecutionResult.CardCreated(CardId("milk"), "Дом", "Текущая неделя", null, 18)
            fake.speechState.value = SpeechState.Success("Добавь купить молоко в проект Дом"); advanceUntilIdle()
            assertEquals(2, fake.executions.size)
            assertEquals(CommandDraft.AddCard("Купить молоко", "Дом"), fake.executions.last().draft)
            assertEquals(VoiceStage.Result, store.state.ui.stage)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun retryAfterNoMatchStartsFreshRecordingWithoutRepeatingFailedCommand() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply { result = CommandExecutionResult.NoMatch("Марс") }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            advanceUntilIdle()
            store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Success("Добавь купить воду в проект Марс")
            advanceUntilIdle()
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            fake.speechState.value = SpeechState.Listening
            store.accept(VoiceIntent.Begin)
            store.accept(VoiceIntent.Begin)
            runCurrent()
            assertEquals(2, fake.starts.size)
            assertEquals(VoiceStage.Listening, store.state.ui.stage)
            assertEquals("", store.state.ui.text)
            assertEquals(1, fake.executions.size)
            fake.speechState.value = SpeechState.Success("Добавь купить воду в проект Работа")
            advanceUntilIdle()
            assertEquals(listOf("Марс", "Работа"), fake.executions.map { it.draft.project })
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun ambiguousAddIsNotCreatedAndCanBeEdited() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech().apply { result = CommandExecutionResult.NeedsProjectSelection(emptyList()) }
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Partial("Добавь задачу в проект Android"); runCurrent()
            advanceTimeBy(2_000); runCurrent()
            fake.speechState.value = SpeechState.Success("Добавь задачу в проект Android"); runCurrent()
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            assertEquals("Уточните команду", store.state.ui.title)
            assertEquals(1, fake.executions.size)
            assertFalse(store.state.ui.canUndo)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun earlyFinalStillWaitsForPauseAndCanBeCancelled() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Partial("Добавь задачу"); runCurrent()
            fake.speechState.value = SpeechState.Success("Добавь задачу"); runCurrent()
            advanceTimeBy(1_999); runCurrent()
            assertTrue(fake.executions.isEmpty())
            store.accept(VoiceIntent.Edit); runCurrent()
            advanceTimeBy(10_000); runCurrent()
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            assertTrue(fake.executions.isEmpty())
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun selectedCandidateIsMarkedOnceAndUndoIsAvailable() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val card = CardCandidate(CardId("card"), "Проверить", ProjectId("p"), "Проект", ColumnId("col"), "Позже", CommandMatchRank.Exact)
        fake.result = CommandExecutionResult.RequiresConfirmation(listOf(card))
        fake.confirmation = CommandCompletionResult.Applied(card.id, 23)
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Partial("Отметь выполненной проверить"); runCurrent()
            advanceTimeBy(2_000); runCurrent()
            fake.speechState.value = SpeechState.Success("Отметь выполненной проверить"); runCurrent()
            assertTrue(fake.confirmed.isEmpty())
            store.accept(VoiceIntent.SelectCandidate("card"))
            store.accept(VoiceIntent.Confirm); store.accept(VoiceIntent.Confirm); runCurrent()
            assertEquals(listOf(CardId("card")), fake.confirmed)
            assertEquals(VoiceStage.Result, store.state.ui.stage)
            store.accept(VoiceIntent.Undo); runCurrent()
            assertEquals(listOf(23L), fake.undone)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun earlyFinalAutomaticallyExecutesOnlyAfterFullPause() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Partial("Добавь задачу"); runCurrent()
            fake.speechState.value = SpeechState.Success("Добавь задачу"); runCurrent()
            advanceTimeBy(1_999); runCurrent(); assertTrue(fake.executions.isEmpty())
            advanceTimeBy(1); runCurrent()
            assertEquals(1, fake.executions.size)
            assertEquals(VoiceStage.Result, store.state.ui.stage)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    @Test fun disabledContextNeverSendsProjectNamesAndEnabledSendsThem() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val enabled = MutableStateFlow(false)
        val dispatcher = StandardTestDispatcher(testScheduler)
        try {
            var store = factory(dispatcher, fake, enabled).create()
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            assertEquals(emptyList(), fake.contexts.single())
            store.dispose()
            enabled.value = true
            store = factory(dispatcher, fake, enabled).create()
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            assertEquals(listOf("Compose"), fake.contexts.last())
            store.dispose()
        } finally { isAssertOnMainThreadEnabled = old }
    }

    @Test fun voiceBatchShowsPreviewCanDeselectAndSavesOnlySelectedRows() = runTest {
        val old = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val fake = FakeSpeech()
        val store = factory(StandardTestDispatcher(testScheduler), fake).create()
        try {
            runCurrent(); store.accept(VoiceIntent.Begin); runCurrent()
            fake.speechState.value = SpeechState.Listening; runCurrent()
            fake.speechState.value = SpeechState.Partial("Добавь купить молоко. Добавь купить хлеб"); runCurrent()
            fake.speechState.value = SpeechState.Success("Добавь купить молоко. Добавь купить хлеб"); runCurrent()
            advanceTimeBy(2_000); runCurrent()
            assertEquals(2, store.state.ui.batchRows.size)
            assertEquals(VoiceStage.Editing, store.state.ui.stage)
            val firstRowId = store.state.ui.batchRows.first().id
            val secondRowId = store.state.ui.batchRows.last().id
            assertTrue(firstRowId != secondRowId, "ids=$firstRowId,$secondRowId")
            store.accept(VoiceIntent.ToggleBatchRow(firstRowId)); advanceUntilIdle()
            assertEquals(1, store.state.ui.batchRows.count { it.selected })
            store.accept(VoiceIntent.EditBatchRow(secondRowId, "Купить хлеб", "Дом", "Текущая неделя")); advanceUntilIdle()
            store.accept(VoiceIntent.Submit); advanceUntilIdle()
            assertEquals(1, fake.executions.size)
            assertEquals("Купить хлеб", (fake.executions.single().draft as CommandDraft.AddCard).title)
            assertEquals("Дом", (fake.executions.single().draft as CommandDraft.AddCard).project)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = old }
    }

    private fun factory(dispatcher: kotlinx.coroutines.CoroutineDispatcher, fake: FakeSpeech, context: MutableStateFlow<Boolean> = MutableStateFlow(true)): VoiceStoreFactory = VoiceStoreFactory(
        DefaultStoreFactory(), object : AppDispatchers {
            override val main = dispatcher
            override val mainImmediate = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        }, VoiceInputUseCase(fake),
        DefaultParseCommandUseCase(), DefaultHighlightCommandUseCase(),
        { draft, _ -> MatchedCommand(draft, CommandMatches.NotRequested, CommandMatches.NotRequested, CommandMatches.NotRequested) },
        { draft -> CommandDates(draft, null, DeadlineResolution.None) },
        object : ObserveBoardUseCase { override fun invoke(projectId: ProjectId) = flowOf(fake.board) },
        { request -> fake.executions += request; fake.result },
        { id, _ -> fake.confirmed += id; fake.confirmation },
        object : UndoActionUseCase { override suspend fun invoke(id: Long): UndoResult { fake.undone += id; return UndoResult.Applied } },
        { context },
        object : ObserveProjectsUseCase { override fun invoke() = flowOf(fake.projects) },
        object : ArchiveProjectUseCase { override suspend fun invoke(projectId: ProjectId) { fake.archived += projectId } },
    )
}

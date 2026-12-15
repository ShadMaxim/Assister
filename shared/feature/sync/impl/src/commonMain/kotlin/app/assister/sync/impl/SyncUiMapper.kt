package app.assister.sync.impl

import app.assister.domain.api.model.*
import app.assister.sync.api.*
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

private fun range(monday: String): String {
    val start = LocalDate.parse(monday)
    fun format(date: LocalDate) = date.toString().split("-").reversed().joinToString(".")
    return "${format(start)} – ${format(start.plus(DatePeriod(days = 6)))}"
}

internal fun syncUiState(profile: SyncStatus, rows: List<UnsentChange>, sessions: List<SyncSession>, zone: TimeZone): SyncUiState {
    if (profile.local) return SyncUiState("Локальный режим", detail = "Данные хранятся на этом устройстве. Для обмена войдите в аккаунт.", needsLogin = true)
    fun time(value: Long) = Instant.fromEpochMilliseconds(value).toLocalDateTime(zone).toString().replace('T', ' ').take(16)
    val last = sessions.firstOrNull()
    val result = last?.outcome
    val rejected = rows.count { it.rejection != null }
    val pending = rows.size - rejected
    val login = profile.email == null || result == SyncOutcome.NeedsAuthentication
    val (label, tone) = when {
        login -> "Требуется вход" to SyncTone.Error
        !profile.workspaceReady -> "Пространство недоступно" to SyncTone.Error
        result == SyncOutcome.Offline -> "Нет связи · в очереди $pending" to SyncTone.Error
        result != null && result !in listOf(SyncOutcome.Success, SyncOutcome.Limit, SyncOutcome.Deferred, SyncOutcome.Rejected) ->
            "Ошибка синхронизации" to SyncTone.Error
        rejected > 0 -> "Отклонено $rejected · в очереди $pending" to SyncTone.Error
        pending > 0 -> "В очереди $pending" to SyncTone.Waiting
        last == null -> "Синхронизация не выполнялась" to SyncTone.Neutral
        else -> "Синхронизировано · очередь 0" to SyncTone.Ok
    }
    val detail = when {
        login -> "Для обмена войдите в аккаунт. Локальные правки сохранены."
        !profile.workspaceReady -> "Не удалось определить рабочее пространство аккаунта."
        result != null && result != SyncOutcome.Success -> result.description()
        profile.automatic -> "Автообмен включён, пока приложение активно."
        pending > 0 -> "Изменения сохранены на устройстве. Запустите синхронизацию, чтобы отправить их."
        else -> "Обмен с сервером запускается вручную."
    }
    return SyncUiState(
        label = label,
        tone = tone,
        detail = detail,
        email = profile.email,
        automatic = profile.automatic,
        revision = profile.revision,
        lastSuccess = last?.lastSuccess?.let(::time),
        changes = rows.map {
            ChangeItem(
                id = it.id,
                title = it.title,
                action = it.action,
                time = time(it.created),
                error = it.rejection?.let(::rejection),
                retry = it.id != profile.importOperation && it.rejection != null && it.rejection !in setOf("unsupported_inbox_return", "card_deleted", "week_closed"),
                week = it.week?.let { w ->
                    WeekItem(range(w.target), "«${w.column}» · ${range(w.suggested)}", w.suggested, w.seen)
                },
                conflict = it.conflict?.let { c -> ConflictItem(c.proposed, time(c.deletedAt), c.seen, c.created) },
            )
        },
        sessions = sessions.map {
            SessionItem(
                id = it.id,
                time = time(it.finished),
                result = it.outcome.description(),
                counts = "Принято ${it.accepted} · ожидает ${it.pending} · отклонено ${it.rejected}" +
                    (it.revision?.let { rev -> " · ревизия $rev" } ?: ""))
        },
        sendLabel = when {
            profile.email == null || !profile.workspaceReady -> null
            tone == SyncTone.Error && result != SyncOutcome.Rejected -> "Повторить отправку"
            else -> "Синхронизировать"
        },
        needsLogin = login,
        canImport = !login && profile.workspaceReady && profile.importOperation == null,
        canDiscardImport = !login && rows.any { it.id == profile.importOperation && it.rejection != null },
        importNotice = when (val id = profile.importOperation) {
            null -> null
            "accepted" -> "Локальные проекты перенесены. Исходная копия осталась на устройстве."
            else -> when (val code = rows.find { it.id == id }?.rejection) {
                null -> if (profile.automatic) "Копия в очереди автообмена." else "Копия подготовлена. Нажмите «Синхронизировать», чтобы отправить её."
                "conflict" -> "Перенос отменён. В аккаунте уже есть совпадающие записи или архивные недели. Данные не перезаписаны."
                else -> "Перенос отклонён. ${rejection(code)}"
            }
        },
    )
}

private fun SyncOutcome.description() = when (this) {
    SyncOutcome.Success -> "Обмен завершён"
    SyncOutcome.Offline -> "Не удалось связаться с сервером. Правки сохранены на устройстве. Проверьте сеть и повторите отправку."
    SyncOutcome.RetryLater -> "Сервер временно недоступен. Повторите позже."
    SyncOutcome.NeedsAuthentication -> "Требуется повторный вход."
    SyncOutcome.ProfileUnavailable -> "Профиль недоступен."
    SyncOutcome.InvalidResponse -> "Сервер вернул неожиданный ответ."
    SyncOutcome.PayloadTooLarge -> "Превышен допустимый размер данных."
    SyncOutcome.CursorAhead, SyncOutcome.RevisionGap -> "Ревизии не совпадают. Не удалось получить все изменения."
    SyncOutcome.LocalStorage -> "Не удалось обновить локальную базу."
    SyncOutcome.Limit -> "Достигнут лимит в 500 пакетов. Запустите обмен ещё раз."
    SyncOutcome.Deferred -> "Часть правок ожидает отправки связанных изменений."
    SyncOutcome.Rejected -> "Сервер отклонил часть правок. Откройте подробности в списке."
    SyncOutcome.RetryUnavailable -> "Эту правку больше нельзя отправить повторно."
}

private fun rejection(code: String) = when (code) {
    "unsupported_inbox_return" -> "Возврат во входящие пока не поддерживается"
    "week_closed" -> "Неделя закрыта · перенос не применён"
    "card_deleted" -> "Карточка удалена · правка не применена"
    "invalid_operation" -> "Некорректная правка"
    "payload_too_large" -> "Превышен допустимый размер правки"
    "conflict", "archive_changed" -> "Объект изменён на сервере"
    "project_archived" -> "Проект в архиве"
    "already_returned" -> "Карточка уже возвращена"
    "unavailable" -> "Объект недоступен"
    else -> "Сервер отклонил правку"
}

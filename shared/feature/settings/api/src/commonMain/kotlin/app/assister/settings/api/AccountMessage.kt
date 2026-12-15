package app.assister.settings.api

import app.assister.core.auth.AccountError
import app.assister.core.auth.AccountStatus

fun AccountStatus.LocalError.messageForUser(): String = when (reason) {
    AccountError.DeleteCleanup -> "Аккаунт удалён. Перезапустите приложение для завершения очистки."
    AccountError.DeleteUnknown -> "Результат удаления неизвестен. Проверьте сеть и перезапустите приложение."
    AccountError.DeleteChanged, AccountError.DeleteExpired -> "Повторите подтверждение удаления."
    AccountError.GlobalCleanupFailed -> "Сессии завершены, но локальная очистка не завершена. Войдите снова для проверки данных."
    AccountError.GlobalRejected, AccountError.GlobalUnconfirmed -> "Выход на всех устройствах не подтверждён."
    AccountError.InvalidCredentials -> "Неверный email или пароль."
    AccountError.RateLimited -> "Слишком много попыток. Попробуйте позже."
    AccountError.Network -> "Нет связи с сервером. Попробуйте ещё раз."
    AccountError.InvalidResponse -> "Не удалось проверить ответ сервера."
    AccountError.UnsentChanges, AccountError.QueueUnavailable, AccountError.ProfileUnavailable -> "Не удалось открыть профиль. Попробуйте ещё раз."
    AccountError.RemoteSignOutUnavailable -> "Выход на устройстве выполнен. Серверную сессию завершить не удалось."
    AccountError.SecureStorageUnavailable -> "Не удалось использовать защищённое хранилище сессии."
    AccountError.SessionExpired -> "Сессия истекла. Войдите снова."
}

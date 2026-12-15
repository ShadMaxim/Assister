package app.assister.settings.api

import app.assister.core.auth.AccountError
import app.assister.core.auth.AccountStatus

fun AccountStatus.LocalError.messageForUser(): String = when (reason) {
    AccountError.DeleteCleanup -> "Аккаунт удалён. Перезапустите приложение для завершения очистки."
    AccountError.DeleteUnknown -> "Результат удаления неизвестен. Проверьте сеть и перезапустите приложение."
    AccountError.DeleteChanged, AccountError.DeleteExpired -> "Повторите подтверждение удаления."
    AccountError.GlobalCleanupFailed -> "Сессии завершены, но локальная очистка не завершена. Войдите снова для проверки данных."
    AccountError.GlobalRejected, AccountError.GlobalUnconfirmed -> "Выход на всех устройствах не подтверждён."
    AccountError.InvalidRecovery -> "Проверьте адрес и ссылку из письма о восстановлении Assister."
    AccountError.ExpiredRecovery -> "Ссылка недействительна, уже использована или устарела. Запросите новое письмо."
    AccountError.RecoveryUnknown -> "Не удалось подтвердить смену пароля. Попробуйте войти с новым паролем или запросите новое письмо."
    AccountError.RecoveryPasswordRejected -> "Запросите новое письмо и выберите более надёжный пароль, отличный от прежнего."
    AccountError.InvalidEmail -> "Проверьте адрес электронной почты."
    AccountError.EmailUnconfirmed -> "Сначала подтвердите адрес по ссылке из письма, затем войдите снова."
    AccountError.WeakPassword -> "Выберите более надёжный пароль из 8 или более символов."
    AccountError.RegistrationDisabled -> "Регистрация сейчас отключена. Можно продолжить локально."
    AccountError.DeliveryFailed -> "Не удалось отправить письмо. Проверьте адрес или попробуйте позже."
    AccountError.InvalidCredentials -> "Неверный email или пароль."
    AccountError.RateLimited -> "Слишком много попыток. Попробуйте позже."
    AccountError.Network -> "Нет связи с сервером. Попробуйте ещё раз."
    AccountError.InvalidResponse -> "Не удалось проверить ответ сервера."
    AccountError.UnsentChanges, AccountError.QueueUnavailable, AccountError.ProfileUnavailable -> "Не удалось открыть профиль. Попробуйте ещё раз."
    AccountError.RemoteSignOutUnavailable -> "Выход на устройстве выполнен. Серверную сессию завершить не удалось."
    AccountError.SecureStorageUnavailable -> "Не удалось использовать защищённое хранилище сессии."
    AccountError.SessionExpired -> "Сессия истекла. Войдите снова."
}

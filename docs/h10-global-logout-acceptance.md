# H10 · Выход на всех устройствах

15.12.2026. Две независимые сессии одноразового аккаунта A в связанном Supabase. Проверка на временной копии приложения с обычными сетевыми транспортами, изолированными базами и тестовыми точками входа.

## Сквозная проверка

1. На macOS выполнить вход через `runAccountPersistenceCheck`, сохранить сессию во временной Keychain и завершить клиент без выхода из аккаунта. ID совпал с аккаунтом A (`H10_MAC_READY`).
2. На Assister_Test войти тем же аккаунтом в отдельном пакете h10live с обычным AssisterApplication. Вызвать `accountController.signOut(SignOutScope.Global)`. Клиент вернулся в локальный профиль, защищённое хранилище пусто (`LOGIN_OK`, `GLOBAL_OK`).
3. Повторно войти на Android, выполнить синхронизацию и проверить наличие проекта H08 в Room. Завершить новую сессию локально (`RELOGIN_SYNC_OK`, `DONE`).
4. Запустить macOS с сохранённой сессией. При обновлении получен `SessionExpired`. Открыт локальный профиль, запись в Keychain отсутствует (`H10_EXPIRED=true`, `H10_MAC_REVOKED_OK`).
5. Заново войти на macOS, перезапустить приложение и проверить восстановление аккаунта A и обычный выход (`H06_REAL_MAC_RESTORE_AND_LOGOUT_OK`).

Архивы данных основного пакета Android до и после проверки побайтово совпали. Эмулятор запущен без сохранения изменений. Тестовые точки входа во временной копии удалены. Диалог проверен по рендеру global-logout.png, в сетевом сценарии действие вызвано через контроллер.

## Ошибки и очередь

На JDK 21 прошли desktopTest, :apps:desktop:compileKotlinDesktop и :apps:android:assembleDebug. Дополнительно выполнены :shared:core:auth:desktopTest и :shared:feature:settings:impl:desktopTest с --rerun.

- [AccountSessionCoordinatorTest](../shared/core/auth/src/commonTest/kotlin/app/assister/core/auth/AccountSessionCoordinatorTest.kt) — 14 из 14. На тестовом транспорте отсутствие связи, HTTP 403 и 503 оставляют сессию и очередь доступными. Проверены устаревшее подтверждение и отказ локальной очистки после успешного отзыва.
- [SettingsStoreTest](../shared/feature/settings/impl/src/commonTest/kotlin/app/assister/settings/impl/SettingsStoreTest.kt) — 5 из 5. Проверены сохранение глобальной области выхода при изменении очереди и ожидании обмена, блокировка на Android при наличии правок.

package app.assister.desktop

internal enum class MainWindowCloseAction { Hide, Exit }

/** Окно скрывается только в фоновом режиме, когда к приложению можно вернуться через значок. */
internal fun mainWindowCloseAction(hidesWindowOnClose: Boolean): MainWindowCloseAction =
    if (hidesWindowOnClose) MainWindowCloseAction.Hide else MainWindowCloseAction.Exit

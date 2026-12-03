package app.assister.core.system.impl

import app.assister.core.system.LoginItemStatus

/** Системный механизм запуска при входе: ServiceManagement на macOS, ключ Run реестра на Windows. */
internal interface LoginItemService {
    fun status(): LoginItemStatus
    fun setEnabled(enabled: Boolean): LoginItemStatus
}

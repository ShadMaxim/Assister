package app.assister.core.platform.impl

import app.assister.core.platform.AppDirectories
import app.assister.core.platform.HostOs
import app.assister.core.platform.cloudProfileDirectoryName
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import java.nio.file.Files
import java.nio.file.Path

/**
 * Каталог профиля desktop: `%APPDATA%/Assister` на Windows, `~/Library/Application Support/Assister`
 * на остальных системах. Каталог создаётся при первом обращении к пути рабочей базы.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DesktopAppDirectories(hostOs: HostOs) : AppDirectories {
    private val directory = desktopDataDirectory(
        hostOs = hostOs,
        userHome = Path.of(System.getProperty("user.home")),
        appData = System.getenv("APPDATA"),
    )

    override val databaseFile: String by lazy {
        Files.createDirectories(directory)
        directory.resolve(DATABASE_FILE).toString()
    }

    override fun cloudDatabaseFile(accountId: String): String {
        val profile = directory.resolve("profiles").resolve("cloud").resolve(cloudProfileDirectoryName(accountId))
        Files.createDirectories(profile)
        return profile.resolve(DATABASE_FILE).toString()
    }

    override val prototypeFile: String = directory.resolve(PROTOTYPE_FILE).toString()

    private companion object {
        const val DATABASE_FILE = "assister-room.db"
        const val PROTOTYPE_FILE = "assister.db"
    }
}

internal fun desktopDataDirectory(hostOs: HostOs, userHome: Path, appData: String?): Path = when (hostOs) {
    HostOs.Windows -> {
        val roamingAppData = appData?.takeIf(String::isNotBlank)?.let(Path::of)
            ?: userHome.resolve("AppData").resolve("Roaming")
        roamingAppData.resolve("Assister")
    }

    else -> userHome.resolve("Library").resolve("Application Support").resolve("Assister")
}

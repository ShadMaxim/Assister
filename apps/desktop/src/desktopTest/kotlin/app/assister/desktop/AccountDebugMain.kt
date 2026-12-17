package app.assister.desktop

import java.nio.file.Files

/** Ручной вход выполняется в отдельном временном профиле с настройками в памяти. */
fun main() {
    val home = Files.createTempDirectory("assister-account-check-")
    System.setProperty("user.home", home.toString())
    System.setProperty("java.util.prefs.PreferencesFactory", ProfileWindowTestPreferencesFactory::class.java.name)
    try {
        if (System.getProperty("assister.testGoogle") == "true") {
            startApplication(authTransport = DesktopGoogleTransport())
        } else if (System.getProperty("assister.testEmailCode") == "true") {
            startApplication(authTransport = DesktopEmailCodeTransport())
        } else startApplication()
    } finally {
        home.toFile().deleteRecursively()
    }
}

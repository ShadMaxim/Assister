package app.assister.desktop

import app.assister.core.database.DatabaseProfile
import java.awt.Frame
import java.awt.Window
import java.nio.file.Files
import java.util.prefs.AbstractPreferences
import java.util.prefs.Preferences
import java.util.prefs.PreferencesFactory
import java.util.concurrent.CompletableFuture
import javax.swing.SwingUtilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Preferences изолированы от системных настроек пользователя даже на macOS. */
class ProfileWindowTestPreferencesFactory : PreferencesFactory {
    private val user = ProfileWindowTestPreferences(null, "")
    private val system = ProfileWindowTestPreferences(null, "")
    override fun userRoot(): Preferences = user
    override fun systemRoot(): Preferences = system
}

private class ProfileWindowTestPreferences(parent: AbstractPreferences?, name: String) : AbstractPreferences(parent, name) {
    private val values = mutableMapOf<String, String>()
    private val children = mutableMapOf<String, ProfileWindowTestPreferences>()
    override fun putSpi(key: String, value: String) { values[key] = value }
    override fun getSpi(key: String): String? = values[key]
    override fun removeSpi(key: String) { values.remove(key) }
    override fun removeNodeSpi() = Unit
    override fun keysSpi(): Array<String> = values.keys.toTypedArray()
    override fun childrenNamesSpi(): Array<String> = children.keys.toTypedArray()
    override fun childSpi(name: String): AbstractPreferences = children.getOrPut(name) { ProfileWindowTestPreferences(this, name) }
    override fun syncSpi() = Unit
    override fun flushSpi() = Unit
}

private fun <T> onSwing(block: () -> T): T {
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(block) }
    return requireNotNull(result).getOrThrow()
}

private suspend fun awaitWindow(excluded: Set<Window> = emptySet()): Window = withTimeout(30_000) {
    while (true) {
        val window = onSwing { Window.getWindows().firstOrNull { it is Frame && it.title == APP_NAME && it.isShowing && it !in excluded } }
        if (window != null) return@withTimeout window
        delay(100)
    }
    error("unreachable")
}

fun main() {
    val home = Files.createTempDirectory("assister-h06-windows-")
    System.setProperty("user.home", home.toString())
    System.setProperty("java.util.prefs.PreferencesFactory", ProfileWindowTestPreferencesFactory::class.java.name)
    var failure: Throwable? = null
    val exitApplication = CompletableFuture<() -> Unit>()
    try {
        startApplication(onExitReady = { exitApplication.complete(it) }, onProfileHostReady = { host ->
            Thread({
                try {
                    runBlocking {
                        val localWindow = awaitWindow()
                        val local = requireNotNull(host.session.value)
                        local.graph.database.boardDao().upsertMeta("h06-window-test", "local")
                        val a = withTimeout(30_000) { host.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
                        check(!onSwing { localWindow.isDisplayable }) { "Local window not disposed" }
                        check(a.graph.database.boardDao().meta("h06-window-test") == null)
                        a.graph.database.boardDao().upsertMeta("h06-window-test", "A")
                        val windowA = awaitWindow(setOf(localWindow))
                        val b = withTimeout(30_000) { host.switchTo(DatabaseProfile.Cloud("22222222-bbbb-4bbb-8bbb-222222222222")) }
                        check(!onSwing { windowA.isDisplayable }) { "Account A window not disposed" }
                        check(b.graph.database.boardDao().meta("h06-window-test") == null)
                        val windowB = awaitWindow(setOf(localWindow, windowA))
                        val again = withTimeout(30_000) { host.switchTo(DatabaseProfile.Local) }
                        check(!onSwing { windowB.isDisplayable }) { "Account B window not disposed" }
                        check(again.graph.database.boardDao().meta("h06-window-test") == "local")
                        awaitWindow(setOf(localWindow, windowA, windowB))
                        println("H06_DESKTOP_REAL_WINDOWS_OK")
                        onSwing { exitApplication.get().invoke() }
                    }
                } catch (error: Throwable) {
                    failure = error
                    error.printStackTrace()
                    onSwing { Window.getWindows().forEach { it.dispose() } }
                    kotlin.system.exitProcess(1)
                }
            }, "h06-window-check").start()
        })
        failure?.let { throw it }
    } finally {
        home.toFile().deleteRecursively()
    }
}

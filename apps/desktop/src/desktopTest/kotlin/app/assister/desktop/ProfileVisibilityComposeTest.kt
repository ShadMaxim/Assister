package app.assister.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.assister.core.database.DatabaseProfile
import dev.zacsweers.metro.createGraphFactory
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

@OptIn(ExperimentalComposeUiApi::class)
class ProfileVisibilityComposeTest {
    @Test fun hidesOldCompositionBeforeAcknowledging() = runBlocking {
        val visibility = DesktopProfileVisibility()
        var disposed = false
        val scene = ImageComposeScene(width = 100, height = 100, density = Density(1f)) {
            ProfileVisibilityGate(visibility) {
                DisposableEffect(Unit) { onDispose { disposed = true } }
            }
        }
        try {
            scene.render()
            val hiding = async { visibility.hideAndAwait() }
            yield()
            assertFalse(hiding.isCompleted)
            scene.render()
            withTimeout(5_000) { hiding.await() }
            assertTrue(disposed)
        } finally {
            scene.close()
            visibility.compositionEnded()
        }
    }
    @Test fun graphSwitchWaitsForComposeAndKeepsAccountsIsolated() = runBlocking {
        val home = Files.createTempDirectory("assister-compose-profile")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val visibility = DesktopProfileVisibility()
        var disposed = false
        val scene = ImageComposeScene(width = 100, height = 100, density = Density(1f)) {
            ProfileVisibilityGate(visibility) {
                DisposableEffect(Unit) { onDispose { disposed = true } }
            }
        }
        val manager = DesktopProfileGraphs(createGraphFactory<DesktopAppGraph.Factory>()) {
            visibility.hideAndAwait()
            check(disposed)
        }
        try {
            val local = manager.switchTo(DatabaseProfile.Local)
            local.graph.database.boardDao().upsertMeta("profile-test", "local")
            scene.render()
            val transition = async { manager.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
            yield()
            assertFalse(transition.isCompleted)
            assertEquals("local", local.graph.database.boardDao().meta("profile-test"))
            scene.render()
            val cloud = withTimeout(5_000) { transition.await() }
            assertTrue(disposed)
            assertNull(cloud.graph.database.boardDao().meta("profile-test"))
        } finally {
            scene.close()
            visibility.compositionEnded()
            manager.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
    @Test fun hostReplacesOldContentWithNewProfile() = runBlocking {
        val home = Files.createTempDirectory("assister-compose-host")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val host = DesktopProfileHost(createGraphFactory<DesktopAppGraph.Factory>())
        val events = mutableListOf<String>()
        val scene = ImageComposeScene(width = 100, height = 100, density = Density(1f)) {
            DesktopProfileHostContent(host) { session ->
                DisposableEffect(session) {
                    events.add("open")
                    onDispose { events.add("close") }
                }
            }
        }
        try {
            val local = host.switchTo(DatabaseProfile.Local)
            local.graph.database.boardDao().upsertMeta("profile-test", "local")
            scene.render()
            assertEquals(listOf("open"), events)
            val switch = async { host.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
            yield()
            assertFalse(switch.isCompleted)
            scene.render()
            val cloud = withTimeout(5_000) { switch.await() }
            assertNull(cloud.graph.database.boardDao().meta("profile-test"))
            scene.render()
            assertEquals(listOf("open", "close", "open"), events)
        } finally {
            scene.close()
            host.compositionEnded()
            host.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
}

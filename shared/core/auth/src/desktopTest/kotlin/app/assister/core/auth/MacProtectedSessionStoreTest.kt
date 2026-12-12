package app.assister.core.auth

import com.sun.jna.Native
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MacProtectedSessionStoreTest {
    @Test fun savesUpdatesAndDeletesOnlyInAnIsolatedKeychain() {
        if (!System.getProperty("os.name").startsWith("Mac")) return
        val security = Native.load("/System/Library/Frameworks/Security.framework/Security", MacKeychain.Security::class.java)
        val cf = Native.load("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", MacKeychain.CoreFoundation::class.java)
        val directory = Files.createTempDirectory("assister-keychain-test-")
        val password = "temporary-test-keychain".toByteArray()
        val reference = PointerByReference()
        val status = security.SecKeychainCreate(directory.resolve("test.keychain").toString(), password.size, password, 0, null, reference)
        password.fill(0)
        assertEquals(0, status, "Could not create isolated keychain")
        val keychain = reference.value
        try {
            val store = MacKeychain(keychain)
            assertEquals(ProtectedSessionRead.Missing, store.read())
            assertTrue(store.write("fake-token-1"))
            assertEquals("fake-token-1", assertIs<ProtectedSessionRead.Found>(store.read()).value)
            assertFalse(store.read().toString().contains("fake-token-1"))
            assertTrue(store.write("fake-token-2"))
            assertEquals("fake-token-2", assertIs<ProtectedSessionRead.Found>(store.read()).value)
            assertFalse(store.write("x".repeat(131_073)))
            assertEquals("fake-token-2", assertIs<ProtectedSessionRead.Found>(store.read()).value)
            assertTrue(store.clear())
            assertEquals(ProtectedSessionRead.Missing, store.read())
            assertTrue(store.clear())
        } finally {
            security.SecKeychainDelete(keychain)
            cf.CFRelease(keychain)
            Files.list(directory).use { paths -> paths.forEach { Files.deleteIfExists(it) } }
            Files.deleteIfExists(directory)
        }
    }
}

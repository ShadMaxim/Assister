package app.assister.core.auth

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

private const val USER = "11111111-aaaa-4aaa-8aaa-111111111111"
private val password = "isolated-keychain-test-only".toByteArray()

private interface TestKeychainApi : Library {
    fun SecKeychainCreate(path: String, passwordLength: Int, password: ByteArray, prompt: Byte, access: Pointer?, result: PointerByReference): Int
    fun SecKeychainOpen(path: String, result: PointerByReference): Int
    fun SecKeychainUnlock(keychain: Pointer, passwordLength: Int, password: ByteArray, usePassword: Byte): Int
    fun SecKeychainDelete(keychain: Pointer): Int
}

private class TestStore(private val keychain: MacKeychain) : ProtectedSessionStore {
    override suspend fun read() = keychain.read()
    override suspend fun write(value: String) = keychain.write(value)
    override suspend fun clear() = keychain.clear()
}

private class TestTransport : AuthTransport {
    override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
        if (path.contains("logout")) return AuthResponse(204, "")
        val refresh = path.contains("grant_type=refresh_token")
        val access = if (refresh) "rotated-access" else "first-access"
        val token = if (refresh) "rotated-refresh" else "first-refresh"
        return AuthResponse(200, """{"access_token":"$access","refresh_token":"$token","expires_in":3600,"user":{"id":"$USER","email":"a@example.invalid"}}""")
    }
}

fun main(args: Array<String>) {
    check(System.getProperty("os.name").startsWith("Mac"))
    val security = Native.load("/System/Library/Frameworks/Security.framework/Security", TestKeychainApi::class.java)
    val cf = Native.load("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", MacKeychain.CoreFoundation::class.java)
    val reference = PointerByReference()
    if (args.isEmpty()) {
        val dir = Files.createTempDirectory("assister-h06-keychain-process-")
        val path = dir.resolve("temporary.keychain").toString()
        check(security.SecKeychainCreate(path, password.size, password, 0, null, reference) == 0)
        val keychain = reference.value
        try {
            for (stage in listOf("signin", "restore_logout", "verify_logout")) {
                val java = System.getProperty("java.home") + "/bin/java"
                val process = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "app.assister.core.auth.KeychainProcessCheckKt", stage, path)
                    .redirectErrorStream(true).start()
                if (!process.waitFor(45, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    error("Test child timed out: $stage")
                }
                check(process.exitValue() == 0) { "Test child failed: $stage; ${process.inputStream.bufferedReader().readText()}" }
            }
            println("H06_MAC_KEYCHAIN_PROCESS_RESTORE_LOGOUT_OK")
        } finally {
            security.SecKeychainDelete(keychain)
            cf.CFRelease(keychain)
            dir.toFile().deleteRecursively()
        }
        return
    }
    check(args.size == 2)
    check(security.SecKeychainOpen(args[1], reference) == 0)
    val keychain = reference.value
    try {
        check(security.SecKeychainUnlock(keychain, password.size, password, 1) == 0)
        val store = TestStore(MacKeychain(keychain))
        var selected = "local"
        val manager = AccountSessionCoordinator(SupabasePasswordAuth(TestTransport()), object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: app.assister.core.auth.PersonalWorkspace?) { selected = userId }
            override suspend fun openLocal() { selected = "local" }
        }, store) { System.currentTimeMillis() / 1000 }
        runBlocking {
            when (args[0]) {
                "signin" -> {
                    manager.signIn("a@example.invalid", "test-password")
                    check(selected == USER && manager.status.value is AccountStatus.SignedIn)
                }
                "restore_logout" -> {
                    manager.restore()
                    check(selected == USER && manager.status.value is AccountStatus.SignedIn)
                    val stored = StoredSessionCodec.decode((store.read() as ProtectedSessionRead.Found).value) as SessionDecodeResult.Valid
                    check(stored.value.session.refreshToken == "rotated-refresh")
                    manager.signOut()
                    check(selected == "local" && manager.status.value == AccountStatus.Local)
                }
                "verify_logout" -> { manager.restore(); check(selected == "local" && manager.status.value == AccountStatus.Local) }
                else -> error("Unknown test stage")
            }
        }
    } finally { cf.CFRelease(keychain) }
}

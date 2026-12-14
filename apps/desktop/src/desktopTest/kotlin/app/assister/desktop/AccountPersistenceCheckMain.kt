package app.assister.desktop

import app.assister.core.auth.AccountError
import app.assister.core.auth.AccountSessionCoordinator
import app.assister.core.auth.AccountStatus
import app.assister.core.auth.AuthResponse
import app.assister.core.auth.AuthTransport
import app.assister.core.auth.ProtectedSessionRead
import app.assister.core.auth.ProtectedSessionStore
import app.assister.core.auth.SessionDecodeResult
import app.assister.core.auth.StoredSessionCodec
import app.assister.core.database.DatabaseProfile
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private const val TEST_ID = "11111111-aaaa-4aaa-8aaa-111111111111"
private val tempPassword = "assister-isolated-check-only".toByteArray()

private interface SecurityApi : Library {
    fun SecKeychainCreate(path: String, passwordLength: Int, password: ByteArray, prompt: Byte, access: Pointer?, result: PointerByReference): Int
    fun SecKeychainOpen(path: String, result: PointerByReference): Int
    fun SecKeychainUnlock(keychain: Pointer, passwordLength: Int, password: ByteArray, usePassword: Byte): Int
    fun SecKeychainDelete(keychain: Pointer): Int
}
private interface FoundationApi : Library { fun CFRelease(value: Pointer) }

/** Мост теста использует ту же реализацию, но ограничивает все операции временной связкой. */
private class IsolatedMacStore(keychain: Pointer) : ProtectedSessionStore {
    private val type = Class.forName("app.assister.core.auth.MacKeychain")
    private val instance = type.getConstructor(Pointer::class.java).newInstance(keychain)
    override suspend fun read() = withContext(Dispatchers.IO) { type.getMethod("read").invoke(instance) as ProtectedSessionRead }
    override suspend fun write(value: String) = withContext(Dispatchers.IO) { type.getMethod("write", String::class.java).invoke(instance, value) as Boolean }
    override suspend fun clear() = withContext(Dispatchers.IO) { type.getMethod("clear").invoke(instance) as Boolean }
}

private class PersistenceCheckTransport(private val stage: String) : AuthTransport {
    override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
        if (path.contains("logout")) return AuthResponse(204, "")
        if (path.contains("refresh_token")) {
            val previous = if (stage == "restore") "rotate" else "signin"
            check(body?.contains("test-refresh-$previous") == true)
            if (stage == "revoked") return AuthResponse(400, """{"error_code":"refresh_token_not_found"}""")
        }
        return AuthResponse(200, """{"access_token":"test-access-$stage","refresh_token":"test-refresh-$stage","expires_in":3600,"user":{"id":"$TEST_ID","email":"test@example.invalid"}}""")
    }
}

fun main(args: Array<String>) {
    check(System.getProperty("os.name").startsWith("Mac"))
    val security = Native.load("/System/Library/Frameworks/Security.framework/Security", SecurityApi::class.java)
    val cf = Native.load("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", FoundationApi::class.java)
    val reference = PointerByReference()
    if (args.isEmpty() || args.size == 1) {
        val fake = args.singleOrNull() == "true"
        val dir = Files.createTempDirectory("assister-h06-real-session-")
        val path = dir.resolve("temporary.keychain").toString()
        check(security.SecKeychainCreate(path, tempPassword.size, tempPassword, 0, null, reference) == 0)
        val keychain = reference.value
        try {
            val store = IsolatedMacStore(keychain)
            if (!fake) println("В открывшемся окне войдите в существующий аккаунт через Настройки → Аккаунт. После входа окно автоматически перезапустится.")
            child("signin", path, dir.toString(), "-", fake)
            val saved = runBlocking { store.read() } as? ProtectedSessionRead.Found ?: error("Тестовый вход не выполнен: сессия отсутствует")
            val decoded = StoredSessionCodec.decode(saved.value) as? SessionDecodeResult.Valid ?: error("Сохранённая тестовая сессия недоступна")
            if (!fake) println("Открываю приложение повторно и проверяю восстановление и выход.")
            if (fake) child("rotate", path, dir.toString(), TEST_ID, true)
            child("restore", path, dir.toString(), decoded.value.session.userId, fake)
            check(runBlocking { store.read() } == ProtectedSessionRead.Missing)
            if (fake) {
                child("signin", path, dir.toString(), "-", true)
                child("revoked", path, dir.toString(), TEST_ID, true)
            }
            println(if (fake) "H06_ISOLATED_PERSISTENCE_HARNESS_OK" else "H06_REAL_MAC_RESTORE_AND_LOGOUT_OK")
        } finally {
            security.SecKeychainDelete(keychain)
            cf.CFRelease(keychain)
            dir.toFile().deleteRecursively()
        }
        return
    }
    check(args.size == 5)
    val (stage, path, home, expectedId, fakeText) = args
    Thread.setDefaultUncaughtExceptionHandler { _, error ->
        System.err.println("Необработанная ошибка тестового приложения: ${error::class.simpleName}")
        kotlin.system.exitProcess(1)
    }
    val fake = fakeText == "true"
    check(security.SecKeychainOpen(path, reference) == 0)
    val keychain = reference.value
    try {
        check(security.SecKeychainUnlock(keychain, tempPassword.size, tempPassword, 1) == 0)
        val store = IsolatedMacStore(keychain)
        System.setProperty("user.home", home)
        System.setProperty("java.util.prefs.PreferencesFactory", ProfileWindowTestPreferencesFactory::class.java.name)
        val coordinator = CompletableFuture<AccountSessionCoordinator>()
        val exit = CompletableFuture<() -> Unit>()
        startApplication(
            sessionStore = store,
            authTransport = if (fake) PersistenceCheckTransport(stage) else null,
            onAccountCoordinatorReady = { coordinator.complete(it) },
            onExitReady = { exit.complete(it) },
            onProfileHostReady = { host ->
                Thread({
                    try {
                        runBlocking {
                            val manager = coordinator.get()
                            if (fake && stage == "signin") manager.signIn("test@example.invalid", "test-password")
                            val signed = withTimeout(if (stage == "signin" && !fake) 600_000 else 45_000) {
                                manager.status.first { it is AccountStatus.SignedIn || (stage != "signin" && it is AccountStatus.LocalError) }
                            }
                            if (stage == "revoked") {
                                check(signed == AccountStatus.LocalError(AccountError.SessionExpired))
                                check(host.session.value?.profile == DatabaseProfile.Local)
                            } else if (stage != "signin") {
                                check(signed is AccountStatus.SignedIn)
                                check(signed.userId == expectedId)
                                withTimeout(30_000) { host.session.first { (it?.profile as? DatabaseProfile.Cloud)?.accountId == expectedId } }
                                if (stage == "restore") {
                                    manager.signOut()
                                    check(manager.status.value == AccountStatus.Local)
                                }
                            }
                            SwingUtilities.invokeLater { exit.get().invoke() }
                        }
                    } catch (error: Throwable) {
                        System.err.println("Не удалось подтвердить этап проверки сессии: ${error::class.simpleName}")
                        kotlin.system.exitProcess(1)
                    }
                }, "h06-account-check").start()
            },
        )
    } finally { cf.CFRelease(keychain) }
}

private fun child(stage: String, path: String, home: String, expected: String, fake: Boolean) {
    val java = System.getProperty("java.home") + "/bin/java"
    val launcher = if (fake) System.getenv("H05_TEST_LAUNCHER") else null
    val command = if (launcher != null) listOf(launcher) else listOf(
        java, "-cp", System.getProperty("java.class.path"), "app.assister.desktop.AccountPersistenceCheckMainKt",
    )
    val process = ProcessBuilder(command + listOf(stage, path, home, expected, fake.toString())).inheritIO().start()
    val timeout = if (fake || stage == "restore") 90L else 600L
    if (!process.waitFor(timeout, TimeUnit.SECONDS)) { process.destroyForcibly(); error("Превышено время проверки входа") }
    check(process.exitValue() == 0) { "Этап проверки сессии завершился ошибкой" }
}

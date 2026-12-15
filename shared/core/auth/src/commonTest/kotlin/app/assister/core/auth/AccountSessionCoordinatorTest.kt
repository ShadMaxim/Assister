package app.assister.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class AccountSessionCoordinatorTest {
    private val sessionJson = """{"access_token":"access","refresh_token":"refresh","expires_in":3600,"user":{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"user@example.com"}}"""

    private class Client : AccountProfileSwitcher, ProtectedSessionStore {
        var encoded: String? = null
        var local = true
        var pending = false
        var failClear = false
        var resumed = 0
        var removals = 0
        var failRemoval = false
        override suspend fun deletionIds() = if (pending) setOf("edit") else emptySet()
        override suspend fun removeDeletedAccount(id: String) {
            check(local && id == "11111111-aaaa-4aaa-8aaa-111111111111")
            if (failRemoval) error("locked")
            removals++
        }
        override suspend fun read() = encoded?.let { ProtectedSessionRead.Found(it) } ?: ProtectedSessionRead.Missing
        override suspend fun write(value: String): Boolean { encoded = value; return true }
        override suspend fun clear(): Boolean {
            if (failClear) return false
            encoded = null
            return true
        }
        override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { local = false }
        override suspend fun openLocal() { local = true }
        override suspend fun hasUnsentChangesBeforeExit() = pending
        override fun resumeAfterBlockedExit() { resumed++ }
        override suspend fun matchesPendingIds(ids: Set<String>) = ids == setOf("edit")
        override suspend fun discardBeforeExit(ids: Set<String>, clearCredentials: suspend () -> Boolean): Boolean {
            if (!matchesPendingIds(ids) || !clearCredentials()) return false
            pending = false
            return true
        }
    }

    @Test fun registrationStaysLocalUntilConfirmedPasswordLogin(): Unit = runBlocking {
        val client = Client()
        var confirmed = false
        var workspaceCalls = 0
        val transport = object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse = when (path) {
                "/auth/v1/signup" -> AuthResponse(200, """{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"user@example.com"}""")
                "/auth/v1/token?grant_type=password" -> if (confirmed) AuthResponse(200, sessionJson)
                    else AuthResponse(400, """{"error_code":"email_not_confirmed"}""")
                WORKSPACE_RPC -> {
                    workspaceCalls++
                    assertEquals("access", bearerToken)
                    AuthResponse(200, """[{"workspace_id":"22222222-aaaa-4aaa-8aaa-111111111111","time_zone":"Europe/Minsk"}]""")
                }
                else -> error("Unexpected request")
            }
        }
        val auth = SupabasePasswordAuth(transport) { "Europe/Minsk" }
        val coordinator = AccountSessionCoordinator(auth, client, client) { 1000L }
        coordinator.register(" user@example.com ", "password")
        assertEquals(AccountStatus.CheckEmail("user@example.com"), coordinator.status.value)
        assertNull(client.encoded)
        coordinator.signIn("user@example.com", "password")
        assertEquals(AccountStatus.LocalError(AccountError.EmailUnconfirmed), coordinator.status.value)
        assertEquals(0, workspaceCalls)
        assertNull(client.encoded)
        check(client.local)
        confirmed = true
        coordinator.signIn("user@example.com", "password")
        assertIs<AccountStatus.SignedIn>(coordinator.status.value)
        assertEquals(1, workspaceCalls)
        check(!client.local && client.encoded != null)
    }

    private class DeletionTransport(private val json: String) : AuthTransport {
        var commit = "deleted"
        var resolution = "deleted"
        var passwordStatus = 200
        var prepareStatus = 200
        var commits = 0
        val ticket = "22222222-aaaa-4aaa-8aaa-222222222222"
        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
            if ("logout" in path) return AuthResponse(204, "")
            if ("token?" in path) return AuthResponse(passwordStatus, json)
            assertEquals(DELETE_ACCOUNT, path)
            fun result(value: String): AuthResponse {
                if (value == "lost") error("offline")
                return AuthResponse(200, """{"result":"$value"}""")
            }
            return when {
                "prepare" in body.orEmpty() -> if (prepareStatus == 200) result(ticket) else AuthResponse(prepareStatus, "")
                "commit" in body.orEmpty() -> {
                    check(ticket in body.orEmpty() && bearerToken == "access")
                    commits++
                    result(commit)
                }
                else -> {
                    check(ticket in body.orEmpty() && bearerToken == null)
                    result(resolution)
                }
            }
        }
    }

    @Test fun deletionNeedsFreshPasswordAndSameQueue() = runBlocking {
        val client = Client().apply { pending = true }
        val server = DeletionTransport(sessionJson)
        val coordinator = AccountSessionCoordinator(SupabasePasswordAuth(server), client, client) { 100 }
        coordinator.signIn("user@example.com", "secret")
        val owner = assertIs<AccountStatus.SignedIn>(coordinator.status.value).userId
        val original = client.encoded
        suspend fun blocked(error: AccountError, ids: Set<String> = setOf("edit")) {
            coordinator.deleteAccount(owner, "secret", ids)
            assertEquals(error, assertIs<AccountStatus.SignedIn>(coordinator.status.value).error)
            assertEquals(original, client.encoded)
            assertEquals(0, client.removals)
            assertEquals(true, client.pending && !client.local)
        }
        server.prepareStatus = 503
        blocked(AccountError.Network)
        server.prepareStatus = 200
        server.passwordStatus = 400
        blocked(AccountError.InvalidCredentials)
        server.passwordStatus = 200
        blocked(AccountError.DeleteChanged, setOf("different"))
        assertEquals(0, server.commits)
        server.commit = "cancelled"
        blocked(AccountError.DeleteExpired)
        server.commit = "lost"
        coordinator.deleteAccount(owner, "secret", setOf("edit"))
        assertEquals(AccountStatus.Deleted, coordinator.status.value)
        assertEquals(null, client.encoded)
        assertEquals(1, client.removals)
        coordinator.deleteAccount(owner, "secret", setOf("edit"))
        assertEquals(2, server.commits)
    }

    @Test fun lostResponseAndFailedCleanupRecoverWithoutRepeatingDeletion() = runBlocking {
        val client = Client()
        val server = DeletionTransport(sessionJson).apply { commit = "lost"; resolution = "lost" }
        fun shell() = AccountSessionCoordinator(SupabasePasswordAuth(server), client, client) { 100 }
        val first = shell()
        first.signIn("user@example.com", "secret")
        first.deleteAccount(assertIs<AccountStatus.SignedIn>(first.status.value).userId, "secret", emptySet())
        assertEquals(AccountStatus.LocalError(AccountError.DeleteUnknown), first.status.value)
        assertEquals(true, client.local && client.encoded!!.startsWith("H11:"))
        assertEquals(0, client.removals)
        server.resolution = "deleted"
        client.failRemoval = true
        val second = shell()
        second.restore()
        assertEquals(AccountStatus.LocalError(AccountError.DeleteCleanup), second.status.value)
        client.failRemoval = false
        server.resolution = "lost"
        assertEquals(true, client.encoded!!.startsWith("H11-done:"))
        val third = shell()
        third.restore()
        assertEquals(AccountStatus.Deleted, third.status.value)
        assertEquals(1, server.commits)
        assertEquals(1, client.removals)
        assertEquals(null, client.encoded)
    }

    @Test fun globalExitRequiresCurrentConsentAndServerConfirmationBeforeDiscard() = runBlocking {
        val client = Client().apply { pending = true }
        var code = 0
        var calls = 0
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                if (!path.contains("logout")) return AuthResponse(200, sessionJson)
                assertEquals("/auth/v1/logout?scope=global", path)
                assertEquals("access", bearerToken)
                assertEquals(true, client.pending && client.encoded != null && !client.local)
                calls++
                if (code == 0) error("offline")
                return AuthResponse(code, "")
            }
        })
        val manager = AccountSessionCoordinator(auth, client, client) { 5000 }
        manager.signIn("user@example.com", "pass")
        manager.signOut(scope = SignOutScope.Global)
        manager.signOut(setOf("old"), SignOutScope.Global)
        assertEquals(0, calls)
        for ((status, error) in listOf(0 to AccountError.GlobalUnconfirmed, 403 to AccountError.GlobalRejected,
            503 to AccountError.GlobalUnconfirmed)) {
            code = status
            manager.signOut(setOf("edit"), SignOutScope.Global)
            assertEquals(error, assertIs<AccountStatus.SignedIn>(manager.status.value).error)
            assertEquals(true, client.pending && client.encoded != null && !client.local)
        }
        assertEquals(5, client.resumed)
        code = 204
        manager.signOut(setOf("edit"), SignOutScope.Global)
        assertEquals(4, calls)
        assertEquals(AccountStatus.Local, manager.status.value)
        assertEquals(true, !client.pending && client.encoded == null && client.local)
    }

    @Test fun localExitRevokesOnlyCurrentSessionEvenAfterRepeatedClick() = runBlocking {
        val first = Client()
        val second = Client()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val requests = mutableListOf<Pair<String, String?>>()
        var login = 0
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                if (path.endsWith("grant_type=password")) {
                    login++
                    return AuthResponse(200, sessionJson.replace(":\"access\"", ":\"access-$login\"")
                        .replace(":\"refresh\"", ":\"refresh-$login\""))
                }
                requests += path to bearerToken
                started.complete(Unit)
                finish.await()
                return AuthResponse(204, "")
            }
        })
        fun coordinator(client: Client) = AccountSessionCoordinator(auth, client, client) { 100 }
        val a = coordinator(first)
        val b = coordinator(second)
        a.signIn("user@example.com", "pass")
        b.signIn("user@example.com", "pass")
        val id = assertIs<AccountStatus.SignedIn>(b.status.value).userId
        val saved = second.encoded
        withTimeout(5000) {
            val exit = launch { a.signOut() }
            started.await()
            val repeated = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { a.signOut() }
            assertEquals(AccountStatus.Local, a.status.value)
            assertEquals(true, first.local)
            assertNull(first.encoded)
            finish.complete(Unit)
            exit.join()
            repeated.join()
        }
        assertEquals(1, requests.size)
        assertEquals("/auth/v1/logout?scope=local" to "access-1", requests.single())
        assertEquals(saved, second.encoded)
        assertEquals("access-2", b.accessTokenFor(id))
        val restarted = coordinator(first)
        restarted.restore()
        assertEquals(AccountStatus.Local, restarted.status.value)
        restarted.signIn("user@example.com", "pass")
        assertEquals("access-3", restarted.accessTokenFor(id))
    }

    @Test fun globalExitLocksBothClientsEvenWhenFirstCannotClearAndSecondHasEdits() = runBlocking {
        var revoked = false
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                if (path == "/auth/v1/logout?scope=global") {
                    revoked = true
                    return AuthResponse(204, "")
                }
                if (revoked && path.endsWith("grant_type=refresh_token")) {
                    return AuthResponse(400, """{"error_code":"refresh_token_not_found"}""")
                }
                return AuthResponse(200, sessionJson.replace("3600", "2"))
            }
        })
        val first = Client().apply { failClear = true }
        val second = Client().apply { pending = true }
        val a = AccountSessionCoordinator(auth, first, first) { 5000 }
        val b = AccountSessionCoordinator(auth, second, second) { 5000 }
        a.signIn("user@example.com", "pass")
        b.signIn("user@example.com", "pass")
        val observer = launch { b.monitorSession() }
        try {
            a.signOut(scope = SignOutScope.Global)
            assertEquals(AccountStatus.LocalError(AccountError.GlobalCleanupFailed), a.status.value)
            assertEquals(true, first.local)
            withTimeout(5000) { b.status.first { it == AccountStatus.LocalError(AccountError.SessionExpired) } }
            assertEquals(true, second.local && second.pending && second.encoded == null)
            val restarted = AccountSessionCoordinator(auth, first, first) { 5000 }
            restarted.restore()
            assertEquals(AccountStatus.LocalError(AccountError.SessionExpired), restarted.status.value)
            assertEquals(true, first.local)
        } finally { observer.cancelAndJoin() }
    }

    @Test fun rejectedExitDoesNotExtendTokenLifetime() = runBlocking {
        var now = 5000L
        val client = Client()
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = when {
                path.contains("logout") -> AuthResponse(403, "")
                path.endsWith("grant_type=refresh_token") -> AuthResponse(400, """{"error_code":"session_expired"}""")
                else -> AuthResponse(200, sessionJson)
            }
        })
        val manager = AccountSessionCoordinator(auth, client, client) { now }
        manager.signIn("user@example.com", "pass")
        now += 3599
        manager.signOut(scope = SignOutScope.Global)
        assertEquals(AccountError.GlobalRejected, assertIs<AccountStatus.SignedIn>(manager.status.value).error)
        val observer = launch { manager.monitorSession() }
        try {
            withTimeout(5000) { manager.status.first { it == AccountStatus.LocalError(AccountError.SessionExpired) } }
            assertEquals(true, client.local)
        } finally { observer.cancelAndJoin() }
    }

    @Test fun resolvesOnlyOneConfirmedPersonalWorkspace() = runBlocking {
        val id = "22222222-bbbb-4bbb-8bbb-222222222222"
        val row = """{"workspace_id":"$id","time_zone":"Europe/Minsk"}"""
        var response = "[$row]"
        val transport = object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                assertEquals("/rest/v1/rpc/ensure_personal_workspace", path)
                assertEquals("access", bearerToken)
                assertEquals("""{"p_time_zone":"UTC"}""", body)
                return AuthResponse(200, response)
            }
        }
        val auth = SupabasePasswordAuth(transport) { "UTC" }
        val session = AuthSession("11111111-aaaa-4aaa-8aaa-111111111111", "user@example.com", "access", "refresh", 3600)
        assertEquals(PersonalWorkspace(id, "Europe/Minsk"), auth.personalWorkspace(session))
        response = "[$row,$row]"
        assertEquals(null, auth.personalWorkspace(session))
        response = "[$row]".replace(id, "invalid")
        assertEquals(null, auth.personalWorkspace(session))
    }

    @Test fun loginAndOfflineLogoutSwitchProfilesBeforeAttemptingNetwork(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val transport = object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                if (path.contains("grant_type")) return AuthResponse(200, sessionJson)
                events += "server-logout"
                error("offline")
            }
        }
        val switcher = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { events += "account:$userId" }
            override suspend fun openLocal() { events += "local" }
        }
        val manager = AccountSessionCoordinator(SupabasePasswordAuth(transport), switcher)
        val account = "11111111-aaaa-4aaa-8aaa-111111111111"
        assertEquals(null, manager.accessTokenFor(account))
        manager.signIn("user@example.com", "pass")
        assertIs<AccountStatus.SignedIn>(manager.status.value)
        assertEquals("access", manager.accessTokenFor(account))
        assertEquals(null, manager.accessTokenFor("22222222-bbbb-4bbb-8bbb-222222222222"))
        manager.signOut()
        assertEquals(null, manager.accessTokenFor(account))
        assertEquals(listOf("account:11111111-aaaa-4aaa-8aaa-111111111111", "local", "server-logout"), events)
        assertEquals(AccountStatus.LocalError(AccountError.RemoteSignOutUnavailable), manager.status.value)
    }

    @Test fun wrongPasswordDoesNotOpenAccount(): Unit = runBlocking {
        var switched = false
        val manager = AccountSessionCoordinator(SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = AuthResponse(400, "")
        }), object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { switched = true }
            override suspend fun openLocal() { switched = true }
        })
        manager.signIn("user@example.com", "wrong")
        assertEquals(false, switched)
        assertEquals(AccountStatus.LocalError(AccountError.InvalidCredentials), manager.status.value)
    }

    @Test fun cancellationDuringProfileSwitchDoesNotLeaveTransitionHalfFinished(): Unit = runBlocking {
        val opening = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val manager = AccountSessionCoordinator(SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = AuthResponse(200, sessionJson)
        }), object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { opening.complete(Unit); finish.await() }
            override suspend fun openLocal() = Unit
        })
        val login = async { manager.signIn("user@example.com", "pass") }
        withTimeout(5_000) { opening.await() }
        login.cancel()
        finish.complete(Unit)
        withTimeout(5_000) { login.join() }
        assertIs<AccountStatus.SignedIn>(manager.status.first { it is AccountStatus.SignedIn })
    }
    @Test fun persistedLoginCanBeRestoredAndLogoutClearsBeforeSwitch() = runBlocking {
        val events = mutableListOf<String>()
        val store = object : ProtectedSessionStore {
            var value: String? = null
            override suspend fun read(): ProtectedSessionRead = value?.let { ProtectedSessionRead.Found(it) } ?: ProtectedSessionRead.Missing
            override suspend fun write(value: String): Boolean { events += "save"; this.value = value; return true }
            override suspend fun clear(): Boolean { events += "clear"; value = null; return true }
        }
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = if (path.contains("grant_type")) AuthResponse(200, sessionJson) else AuthResponse(204, "")
        })
        val profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { events += "account" }
            override suspend fun openLocal() { events += "local" }
        }
        AccountSessionCoordinator(auth, profiles, store) { 5000 }.signIn("user@example.com", "pass")
        assertEquals(listOf("save", "account"), events)
        events.clear()
        val afterRestart = AccountSessionCoordinator(auth, profiles, store) { 6000 }
        afterRestart.restore()
        assertEquals(listOf("save", "account"), events)
        assertIs<AccountStatus.SignedIn>(afterRestart.status.value)
        events.clear()
        afterRestart.signOut()
        assertEquals(listOf("clear", "local"), events)
        assertEquals(AccountStatus.Local, afterRestart.status.value)
        assertEquals(null, store.value)
    }

    @Test fun pendingOrUnreadableQueueKeepsCredentialsAndAllowsRetry() = runBlocking {
        var attempts = 0
        var resumed = 0
        var cleared = 0
        var local = false
        var revoked = 0
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                if (path.contains("grant_type")) return AuthResponse(200, sessionJson)
                if (path == "/auth/v1/logout?scope=local") revoked++
                return AuthResponse(204, "")
            }
        })
        val profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) = Unit
            override suspend fun openLocal() { local = true }
            override suspend fun hasUnsentChangesBeforeExit(): Boolean = when (++attempts) {
                1 -> true
                2 -> error("Room unavailable")
                else -> false
            }
            override fun resumeAfterBlockedExit() { resumed++ }
        }
        val store = object : ProtectedSessionStore {
            override suspend fun read() = ProtectedSessionRead.Missing
            override suspend fun write(value: String) = true
            override suspend fun clear(): Boolean { cleared++; return true }
        }
        val manager = AccountSessionCoordinator(auth, profiles, store) { 5000 }
        manager.signIn("user@example.com", "pass")
        val controller = ScopedAccountController(manager, this)
        for (error in listOf(AccountError.UnsentChanges, AccountError.QueueUnavailable)) {
            controller.signOut()
            controller.signOut()
            withTimeout(5000) { manager.status.first { it is AccountStatus.SignedIn && it.error == error } }
            assertEquals(0, cleared)
            assertEquals(0, revoked)
            assertEquals(false, local)
        }
        assertEquals(2, resumed)
        manager.signOut()
        assertEquals(AccountStatus.Local, manager.status.value)
        assertEquals(1, cleared)
        assertEquals(1, revoked)
        assertEquals(true, local)
    }

    @Test fun changedConsentAndStorageFailureKeepTheSessionUntilConfirmedDiscard() = runBlocking {
        var local = false
        var allowClear = false
        var clears = 0
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) =
                if (path.contains("grant_type")) AuthResponse(200, sessionJson) else AuthResponse(204, "")
        })
        val profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) = Unit
            override suspend fun openLocal() { local = true }
            override suspend fun hasUnsentChangesBeforeExit() = true
            override suspend fun discardBeforeExit(ids: Set<String>, clearCredentials: suspend () -> Boolean) =
                ids == setOf("current") && clearCredentials()
        }
        val store = object : ProtectedSessionStore {
            override suspend fun read() = ProtectedSessionRead.Missing
            override suspend fun write(value: String) = true
            override suspend fun clear(): Boolean { clears++; return allowClear }
        }
        val manager = AccountSessionCoordinator(auth, profiles, store) { 5000 }
        manager.signIn("user@example.com", "pass")
        val controller = ScopedAccountController(manager, this, discardScopes = setOf(SignOutScope.Local))
        assertEquals(DiscardResult.Blocked, controller.discardAndSignOut(setOf("current"), SignOutScope.Global))
        assertNull(assertIs<AccountStatus.SignedIn>(manager.status.value).error)
        assertEquals(DiscardResult.QueueChanged, controller.discardAndSignOut(setOf("old")))
        assertEquals(0, clears)
        assertEquals(DiscardResult.Blocked, controller.discardAndSignOut(setOf("current")))
        assertEquals(AccountError.SecureStorageUnavailable, assertIs<AccountStatus.SignedIn>(manager.status.value).error)
        assertEquals(false, local)
        allowClear = true
        assertEquals(DiscardResult.SignedOut, controller.discardAndSignOut(setOf("current")))
        assertEquals(true, local)
        assertEquals(AccountStatus.Local, manager.status.value)
    }

    @Test fun failedStorageNeverOpensAccountOrPretendsLogoutSucceeded() = runBlocking {
        var failWrite = true
        var failClear = false
        var localOpened = false
        var accountOpened = false
        val store = object : ProtectedSessionStore {
            override suspend fun read(): ProtectedSessionRead = ProtectedSessionRead.Missing
            override suspend fun write(value: String): Boolean = !failWrite
            override suspend fun clear(): Boolean = !failClear
        }
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = if (path.contains("grant_type")) AuthResponse(200, sessionJson) else AuthResponse(204, "")
        })
        val profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { accountOpened = true }
            override suspend fun openLocal() { localOpened = true }
        }
        val manager = AccountSessionCoordinator(auth, profiles, store) { 5000 }
        manager.signIn("user@example.com", "pass")
        assertEquals(false, accountOpened)
        assertEquals(AccountStatus.LocalError(AccountError.SecureStorageUnavailable), manager.status.value)
        failWrite = false
        manager.signIn("user@example.com", "pass")
        assertEquals(true, accountOpened)
        failClear = true
        manager.signOut()
        assertEquals(false, localOpened)
        assertEquals(AccountError.SecureStorageUnavailable, assertIs<AccountStatus.SignedIn>(manager.status.value).error)
    }

}

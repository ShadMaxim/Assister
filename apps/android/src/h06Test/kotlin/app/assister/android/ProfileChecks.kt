package app.assister.android

import app.assister.core.auth.SignOutScope
import app.assister.core.auth.AccountError
import app.assister.core.auth.AccountStatus
import app.assister.core.auth.AndroidProtectedSessionStore
import app.assister.core.auth.DiscardResult
import app.assister.core.auth.ProtectedSessionRead
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private const val OWNER = "11111111-aaaa-4aaa-8aaa-111111111111"
private const val MARKER = "h06-auth-check"

// Run after a21Restart with one pending import.
internal suspend fun ProfileTestApplication.checkDiscard() {
    accountCoordinator.status.first { it is AccountStatus.SignedIn }
    profileReady.first { it }
    val controller = graph.accountController
    val previous = profileScope
    val id = checkNotNull(graph.boardDao.meta("sync.h07.operation"))
    check(controller.discardScopes == setOf(SignOutScope.Local))
    check(controller.discardAndSignOut(setOf(id), SignOutScope.Global) == DiscardResult.Blocked)
    accountCoordinator.signOut(scope = SignOutScope.Global)
    check((controller.status.value as AccountStatus.SignedIn).error == AccountError.UnsentChanges)
    check(globalRequests == 0 && graph.boardDao.meta("sync.h07.operation") == id)
    accountCoordinator.signOut()
    check((controller.status.value as AccountStatus.SignedIn).error == AccountError.UnsentChanges)
    check(controller.discardAndSignOut(setOf("stale")) == DiscardResult.QueueChanged)
    check(previous.isActive && graph.boardDao.meta("sync.h07.operation") == id)
    offlineLogout = true
    try {
        check(controller.discardAndSignOut(setOf(id)) == DiscardResult.SignedOut)
    } finally {
        offlineLogout = false
    }
    check(controller.status.value == AccountStatus.LocalError(AccountError.RemoteSignOutUnavailable))
    check(!previous.isActive && isLocalProfile)
    check(AndroidProtectedSessionStore(this).read() == ProtectedSessionRead.Missing)
    accountCoordinator.signIn("a@example.invalid", "fake-password")
    profileReady.first { it }
    check(!isLocalProfile && graph.boardDao.meta("sync.h07.operation") == null)
    check(graph.unsentChanges().first().isEmpty())
    accountCoordinator.signOut()
    check(isLocalProfile)
}

// Run after authCheck, with markers in the three independent databases.
internal suspend fun ProfileTestApplication.checkInterruptedDeletion() {
    accountCoordinator.status.first { it == AccountStatus.Local }
    accountCoordinator.signIn("a@example.invalid", "fake-password")
    profileReady.first { it }
    check(graph.boardDao.meta(MARKER) == "A")
    expireDeletion = true
    accountCoordinator.deleteAccount(OWNER, "fake-password", emptySet())
    check((accountCoordinator.status.value as AccountStatus.SignedIn).error == AccountError.DeleteExpired)
    check(graph.boardDao.meta(MARKER) == "A")
    expireDeletion = false
    loseDeletionResponse = true
    accountCoordinator.deleteAccount(OWNER, "fake-password", emptySet())
    check(accountCoordinator.status.value == AccountStatus.LocalError(AccountError.DeleteUnknown))
    check(isLocalProfile && graph.boardDao.meta(MARKER) == "local")
    check(withContext(Dispatchers.IO) { File(graph.appDirectories.cloudDatabaseFile(OWNER)).exists() })
}

internal suspend fun ProfileTestApplication.checkRecoveredDeletion() {
    accountCoordinator.status.first { it == AccountStatus.Deleted }
    check(isLocalProfile && graph.boardDao.meta(MARKER) == "local")
    check(AndroidProtectedSessionStore(this).read() == ProtectedSessionRead.Missing)
    withContext(Dispatchers.IO) {
        val path = graph.appDirectories.cloudDatabaseFile(OWNER)
        check(listOf("", "-wal", "-shm", "-journal").none { File(path + it).exists() })
    }
    accountCoordinator.signIn("b@example.invalid", "fake-password")
    check(graph.boardDao.meta(MARKER) == "B")
    accountCoordinator.signOut()
    check(isLocalProfile)
}

// Run after authCheck, before deleting A.
internal suspend fun ProfileTestApplication.checkGlobalExit() {
    accountCoordinator.status.first { it == AccountStatus.Local }
    accountCoordinator.signIn("a@example.invalid", "fake-password")
    profileReady.first { it }
    val controller = graph.accountController
    val previous = profileScope
    val store = AndroidProtectedSessionStore(this)
    offlineLogout = true
    try {
        accountCoordinator.signOut(scope = SignOutScope.Global)
        check((controller.status.value as AccountStatus.SignedIn).error == AccountError.GlobalUnconfirmed)
        check(globalRequests == 1 && previous.isActive && graph.boardDao.meta(MARKER) == "A")
        check(store.read() is ProtectedSessionRead.Found)
    } finally {
        offlineLogout = false
    }
    controller.signOut(SignOutScope.Global)
    controller.status.first { it == AccountStatus.Local }
    check(globalRequests == 2 && !previous.isActive && isLocalProfile)
    check(store.read() == ProtectedSessionRead.Missing && graph.boardDao.meta(MARKER) == "local")
}

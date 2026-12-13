package app.assister.data.board

import app.assister.core.auth.AccountController
import app.assister.core.auth.AccountSyncAccess
import app.assister.core.auth.AssisterAuthConfig
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import kotlin.time.Clock
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

@BindingContainer
@ContributesTo(AppScope::class)
object RevisionDownloadBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun syncCoordinator(
        database: AssisterDatabase,
        profile: DatabaseProfile,
        clock: Clock,
        account: AccountController,
        download: ProfileRevisionDownload,
    ): ProfileSyncCoordinator = ProfileSyncCoordinator(
        profile, database, clock, download, (account as? AccountSyncAccess) ?: AccountSyncAccess { null },
        HttpsRevisionPageTransport(AssisterAuthConfig.PROJECT_URL, AssisterAuthConfig.PUBLISHABLE_KEY),
    )

    @Provides
    @SingleIn(AppScope::class)
    fun revisionDownload(
        database: AssisterDatabase,
        profile: DatabaseProfile,
        clock: Clock,
        dispatchers: AppDispatchers,
        account: AccountController,
    ): ProfileRevisionDownload {
        val transport = HttpsRevisionPageTransport(AssisterAuthConfig.PROJECT_URL, AssisterAuthConfig.PUBLISHABLE_KEY)
        return ProfileRevisionDownload(
            profile = profile,
            database = database,
            clock = clock,
            dispatchers = dispatchers,
            access = (account as? AccountSyncAccess) ?: AccountSyncAccess { null },
            revisions = RevisionPageClient(transport),
            snapshots = SnapshotPageClient(transport),
        )
    }
}

package app.assister.core.auth

import app.assister.core.platform.AppDirectories
import app.assister.core.platform.cloudProfileDirectoryName
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only after the profile graph and its Room database have closed. */
suspend fun AppDirectories.removeDeletedProfile(id: String) = withContext(Dispatchers.IO) {
    val profile = File(cloudDatabaseFile(cloudProfileDirectoryName(id)))
    val protectedFiles = listOfNotNull(databaseFile, prototypeFile).map { File(it).canonicalFile }
    val files = listOf("-wal", "-shm", "-journal", "").map { File(profile.path + it) }
    check(files.all { it.canonicalFile !in protectedFiles && !it.isDirectory })
    files.forEach { check(it.delete() || !it.exists()) }
}

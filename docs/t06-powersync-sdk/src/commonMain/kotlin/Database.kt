import androidx.room3.*
import kotlinx.coroutines.flow.Flow
@Entity data class Task(@PrimaryKey val id: String, val title: String)
@Dao interface TaskDao {
    @Insert suspend fun insert(task: Task)
    @Query("UPDATE Task SET title = :title WHERE id = :id") suspend fun update(id: String, title: String)
    @Transaction suspend fun commitPair() { insert(Task("one", "initial")); update("one", "final") }
    @Transaction suspend fun rollback() { update("one", "rolled back"); error("rollback") }
    @Query("SELECT * FROM Task WHERE id = :id") fun watch(id: String): Flow<Task?>
}
@androidx.room3.Database(entities = [Task::class], version = 1)
@ConstructedBy(DatabaseConstructor::class)
abstract class Database : RoomDatabase() { abstract fun tasks(): TaskDao }
@Suppress("KotlinNoActualForExpect")
expect object DatabaseConstructor : RoomDatabaseConstructor<Database>

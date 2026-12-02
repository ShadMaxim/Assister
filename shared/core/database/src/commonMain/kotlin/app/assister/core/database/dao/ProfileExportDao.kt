package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import app.assister.core.database.entity.CardCommentEntity
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.CardLabelEntity
import app.assister.core.database.entity.CardLinkEntity
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.LabelEntity
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.WeekSummaryCardEntity

/** Согласованный снимок данных профиля для выгрузки (L05): только живые записи, без служебных таблиц. */
data class ProfileExportData(
    val projects: List<ProjectEntity>,
    val columns: List<ColumnEntity>,
    val cards: List<CardEntity>,
    val checklistItems: List<ChecklistItemEntity>,
    val labels: List<LabelEntity>,
    val cardLabels: List<CardLabelEntity>,
    val links: List<CardLinkEntity>,
    val comments: List<CardCommentEntity>,
    val weeks: List<ClosedWeekEntity>,
    val weekProjects: List<ClosedWeekProjectEntity>,
    val weekCards: List<WeekSummaryCardEntity>,
    val meta: List<MetaEntity>,
)

@Dao
abstract class ProfileExportDao {

    /** Все чтения идут в одной транзакции, поэтому снимок не видит промежуточных записей. */
    @Transaction
    open suspend fun snapshot(): ProfileExportData = ProfileExportData(
        projects = projects(),
        columns = columns(),
        cards = cards(),
        checklistItems = checklistItems(),
        labels = labels(),
        cardLabels = cardLabels(),
        links = links(),
        comments = comments(),
        weeks = weeks(),
        weekProjects = weekProjects(),
        weekCards = weekCards(),
        meta = meta(),
    )

    @Query("SELECT * FROM projects WHERE deleted_at IS NULL ORDER BY sort_key, id")
    protected abstract suspend fun projects(): List<ProjectEntity>

    @Query(
        "SELECT board_columns.* FROM board_columns JOIN projects ON projects.id = board_columns.project_id " +
            "WHERE board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL ORDER BY board_columns.sort_key, board_columns.id",
    )
    protected abstract suspend fun columns(): List<ColumnEntity>

    @Query(
        "SELECT * FROM cards WHERE deleted_at IS NULL AND (column_id IS NULL OR column_id IN " +
            "(SELECT board_columns.id FROM board_columns JOIN projects ON projects.id = board_columns.project_id " +
            "WHERE board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL)) ORDER BY sort_key, id",
    )
    protected abstract suspend fun cards(): List<CardEntity>

    @Query("SELECT * FROM checklist_items WHERE deleted_at IS NULL ORDER BY sort_key, id")
    protected abstract suspend fun checklistItems(): List<ChecklistItemEntity>

    @Query("SELECT * FROM labels WHERE deleted_at IS NULL ORDER BY normalized_name, id")
    protected abstract suspend fun labels(): List<LabelEntity>

    @Query("SELECT * FROM card_labels WHERE deleted_at IS NULL ORDER BY created_at, id")
    protected abstract suspend fun cardLabels(): List<CardLabelEntity>

    @Query("SELECT * FROM card_links WHERE deleted_at IS NULL ORDER BY sort_key, id")
    protected abstract suspend fun links(): List<CardLinkEntity>

    @Query("SELECT * FROM card_comments WHERE deleted_at IS NULL ORDER BY created_at, id")
    protected abstract suspend fun comments(): List<CardCommentEntity>

    @Query("SELECT * FROM closed_weeks ORDER BY week_start")
    protected abstract suspend fun weeks(): List<ClosedWeekEntity>

    @Query("SELECT * FROM closed_week_projects ORDER BY week_start, project_id")
    protected abstract suspend fun weekProjects(): List<ClosedWeekProjectEntity>

    @Query("SELECT * FROM week_summary_cards ORDER BY week_start, position, card_id")
    protected abstract suspend fun weekCards(): List<WeekSummaryCardEntity>

    @Query("SELECT * FROM meta WHERE key LIKE 'settings.%' OR key = 'account_time_zone' ORDER BY key")
    protected abstract suspend fun meta(): List<MetaEntity>
}

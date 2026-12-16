package top.iptv18.streams.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * A download (movie, episode, catch-up) or a live recording, saved under Download/Solapuri/… (schema v3).
 * [kind] is RECORDING, MOVIE, EPISODE or CATCHUP; [status] QUEUED, RUNNING, DONE, FAILED or CANCELLED.
 */
@Entity(tableName = "media_job")
data class MediaJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val status: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    /** What to fetch: the content kind, item and (catch-up) times, resolved to a stream address when it starts. */
    val playlistId: Long,
    val contentKind: String,
    val itemId: String,
    val contextId: String?,
    val startMs: Long?,
    val endMs: Long?,
    /** Recordings: when to stop (epoch ms). */
    val stopAtMs: Long?,
    /** Saved file (content:// on Android 10+, file:// before) and where it shows in the Files app. */
    val fileUri: String?,
    val folder: String,
    val fileName: String?,
    val bytes: Long = 0,
    val totalBytes: Long? = null,
    val error: String? = null,
    val createdAt: Long,
    val finishedAt: Long? = null,
)

@Dao
interface MediaJobDao {
    @Query("SELECT * FROM media_job ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MediaJobEntity>>

    @Query("SELECT * FROM media_job WHERE id = :id")
    suspend fun get(id: Long): MediaJobEntity?

    @Query("SELECT * FROM media_job WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAt")
    suspend fun active(): List<MediaJobEntity>

    @Insert
    suspend fun insert(job: MediaJobEntity): Long

    @Update
    suspend fun update(job: MediaJobEntity)

    @Query("UPDATE media_job SET bytes = :bytes, totalBytes = :total WHERE id = :id")
    suspend fun progress(id: Long, bytes: Long, total: Long?)

    @Query("DELETE FROM media_job WHERE id = :id")
    suspend fun delete(id: Long)
}

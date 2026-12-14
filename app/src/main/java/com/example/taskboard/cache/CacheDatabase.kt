package com.example.taskboard.cache

import android.content.Context
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/*
 * Offline cache of server data (teams and tasks). It is a copy of what the server returned,
 * so it can be rebuilt at any time: the destructive fallback below is intentional, and the
 * study plan (plan.db) is a separate database that is never touched here.
 */

@Entity(tableName = "cached_teams")
data class CachedTeam(
    @PrimaryKey val id: Int,
    val name: String,
    val description: String?,
    val ownerId: Int,
    val membersCount: Int,
    val myRole: String
)

@Entity(tableName = "cached_tasks")
data class CachedTask(
    @PrimaryKey val id: Int,
    val teamId: Int,
    val title: String,
    val description: String?,
    val category: String,
    val priority: String,
    val status: String,
    val dueDate: String?,
    val assigneeId: Int?
)

/** A status change made while offline, waiting to be sent. Applied in insertion order. */
@Entity(tableName = "pending_status")
data class PendingStatus(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Int,
    val status: String,
    val createdAt: Long
)

@Dao
interface CacheDao {
    @Query("SELECT * FROM cached_teams ORDER BY name")
    fun observeTeams(): Flow<List<CachedTeam>>

    @Query("SELECT * FROM cached_teams WHERE id = :teamId LIMIT 1")
    suspend fun team(teamId: Int): CachedTeam?

    @Upsert
    suspend fun upsertTeams(teams: List<CachedTeam>)

    @Query("DELETE FROM cached_teams WHERE id NOT IN (:keep)")
    suspend fun deleteTeamsNotIn(keep: List<Int>)

    @Query("DELETE FROM cached_teams")
    suspend fun deleteAllTeams()

    @Query("SELECT * FROM cached_tasks WHERE teamId = :teamId ORDER BY id")
    fun observeTasks(teamId: Int): Flow<List<CachedTask>>

    @Query("SELECT COUNT(*) FROM cached_tasks WHERE teamId = :teamId")
    suspend fun taskCount(teamId: Int): Int

    @Upsert
    suspend fun upsertTasks(tasks: List<CachedTask>)

    @Query("DELETE FROM cached_tasks WHERE teamId = :teamId")
    suspend fun deleteTasksOf(teamId: Int)

    @Query("DELETE FROM cached_tasks WHERE teamId NOT IN (:keep)")
    suspend fun deleteTasksNotIn(keep: List<Int>)

    @Query("DELETE FROM cached_tasks")
    suspend fun deleteAllTasks()

    @Insert
    suspend fun addPending(op: PendingStatus)

    @Query("SELECT * FROM pending_status ORDER BY id")
    suspend fun pendingStatuses(): List<PendingStatus>

    @Query("SELECT COUNT(*) FROM pending_status")
    suspend fun pendingCount(): Int

    @Query("DELETE FROM pending_status WHERE id = :id")
    suspend fun removePending(id: Long)

    @Query("DELETE FROM pending_status")
    suspend fun deleteAllPending()
}

@Database(
    entities = [CachedTeam::class, CachedTask::class, PendingStatus::class],
    version = 2,
    exportSchema = false
)
abstract class CacheDatabase : RoomDatabase() {
    abstract fun dao(): CacheDao

    companion object {
        fun create(context: Context): CacheDatabase =
            Room.databaseBuilder(context.applicationContext, CacheDatabase::class.java, "remote_cache.db")
                .fallbackToDestructiveMigration(true)   // safe: this is a disposable copy of server data
                .build()
    }
}

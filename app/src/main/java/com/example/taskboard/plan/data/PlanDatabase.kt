package com.example.taskboard.plan.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import com.example.taskboard.Category
import com.example.taskboard.Priority
import com.example.taskboard.TaskStatus
import com.example.taskboard.plan.ActivityItem
import com.example.taskboard.plan.ActivityKind
import com.example.taskboard.plan.PlanTask
import kotlinx.coroutines.flow.Flow

// ------------------------------------------------------------------ entities

@Entity(tableName = "plan_tasks")
data class PlanTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String,
    val category: Category,
    val priority: Priority,
    val status: TaskStatus,
    val estimateMinutes: Int,
    val createdAt: Long,
    val updatedAt: Long
)

/** "taskId can start only when prerequisiteId is done": many-to-many between tasks. */
@Entity(
    tableName = "plan_prerequisites",
    primaryKeys = ["taskId", "prerequisiteId"],
    foreignKeys = [
        ForeignKey(entity = PlanTaskEntity::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PlanTaskEntity::class, parentColumns = ["id"], childColumns = ["prerequisiteId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("prerequisiteId")]
)
data class PrerequisiteEntity(val taskId: Long, val prerequisiteId: Long)

@Entity(tableName = "plan_activity")
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val kind: ActivityKind,
    val taskId: Long?,
    val taskTitle: String,          // snapshot: the entry stays readable after the task is deleted
    val details: String,
    val previousStatus: TaskStatus? = null
)

// ------------------------------------------------------------------ DAOs

@Dao
interface PlanTaskDao {
    @Query("SELECT * FROM plan_tasks ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<PlanTaskEntity>>

    @Query("SELECT * FROM plan_prerequisites")
    fun observeLinks(): Flow<List<PrerequisiteEntity>>

    @Query("SELECT * FROM plan_tasks")
    suspend fun all(): List<PlanTaskEntity>

    @Query("SELECT * FROM plan_tasks WHERE id = :id")
    suspend fun get(id: Long): PlanTaskEntity?

    @Query("SELECT * FROM plan_prerequisites")
    suspend fun allLinks(): List<PrerequisiteEntity>

    @Query("SELECT t.* FROM plan_tasks t INNER JOIN plan_prerequisites p ON p.prerequisiteId = t.id WHERE p.taskId = :taskId")
    suspend fun prerequisiteTasks(taskId: Long): List<PlanTaskEntity>

    @Query("SELECT COUNT(*) FROM plan_tasks")
    suspend fun count(): Int

    @Insert
    suspend fun insert(task: PlanTaskEntity): Long

    @Update
    suspend fun update(task: PlanTaskEntity)

    @Query("UPDATE plan_tasks SET status = :status, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: Long, status: TaskStatus, now: Long)

    @Query("DELETE FROM plan_tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM plan_prerequisites WHERE taskId = :taskId")
    suspend fun clearPrerequisites(taskId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addLinks(links: List<PrerequisiteEntity>)
}

@Dao
interface ActivityDao {
    @Query("SELECT * FROM plan_activity ORDER BY timestamp DESC, id DESC LIMIT 200")
    fun observeRecent(): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM plan_activity WHERE id = :id")
    suspend fun get(id: Long): ActivityEntity?

    @Insert
    suspend fun insert(entry: ActivityEntity): Long

    @Query("DELETE FROM plan_activity")
    suspend fun clear()
}

// ------------------------------------------------------------------ converters and database

class PlanConverters {
    @TypeConverter fun category(v: Category): String = v.name
    @TypeConverter fun toCategory(v: String): Category = Category.valueOf(v)
    @TypeConverter fun priority(v: Priority): String = v.name
    @TypeConverter fun toPriority(v: String): Priority = Priority.valueOf(v)
    @TypeConverter fun status(v: TaskStatus): String = v.name
    @TypeConverter fun toStatus(v: String): TaskStatus = TaskStatus.valueOf(v)
    @TypeConverter fun kind(v: ActivityKind): String = v.name
    @TypeConverter fun toKind(v: String): ActivityKind = ActivityKind.valueOf(v)
}

@Database(
    entities = [PlanTaskEntity::class, PrerequisiteEntity::class, ActivityEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(PlanConverters::class)
abstract class PlanDatabase : RoomDatabase() {
    abstract fun tasks(): PlanTaskDao
    abstract fun activity(): ActivityDao

    companion object {
        fun create(context: Context): PlanDatabase =
            Room.databaseBuilder(context.applicationContext, PlanDatabase::class.java, "plan.db").build()
    }
}

fun PlanTaskEntity.toModel() = PlanTask(id, title, notes, category, priority, status, estimateMinutes, updatedAt)

fun ActivityEntity.toModel() = ActivityItem(id, timestamp, kind, taskId, taskTitle, details, previousStatus)

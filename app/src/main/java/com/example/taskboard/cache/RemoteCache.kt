package com.example.taskboard.cache

import androidx.room.withTransaction
import com.example.taskboard.TaskDto
import com.example.taskboard.TeamDto
import com.example.taskboard.cache.PendingStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Maps between cached rows and the DTOs the UI already uses, and keeps the cache consistent. */
class RemoteCache(private val db: CacheDatabase) {

    private val dao = db.dao()

    fun teams(): Flow<List<TeamDto>> = dao.observeTeams().map { rows -> rows.map { it.toDto() } }

    fun tasks(teamId: Int): Flow<List<TaskDto>> = dao.observeTasks(teamId).map { rows -> rows.map { it.toDto() } }

    /** The team row (name, description, role) if it was seen before, for offline team screens. */
    suspend fun team(teamId: Int): TeamDto? = dao.team(teamId)?.toDto()

    suspend fun taskCount(teamId: Int): Int = dao.taskCount(teamId)

    /** Replaces the list of teams. Teams the user no longer belongs to are removed with their tasks. */
    suspend fun saveTeams(teams: List<TeamDto>) = db.withTransaction {
        if (teams.isEmpty()) {
            dao.deleteAllTasks()
            dao.deleteAllTeams()
        } else {
            val ids = teams.map { it.id }
            dao.deleteTasksNotIn(ids)
            dao.deleteTeamsNotIn(ids)
        }
        dao.upsertTeams(teams.map { it.toEntity() })
    }

    /**
     * Replaces all tasks of one team with the unfiltered list from the server.
     * Status changes that are still waiting to be sent are kept on top of the server data,
     * so a refresh does not undo what the user did offline.
     */
    suspend fun saveTasks(teamId: Int, tasks: List<TaskDto>) = db.withTransaction {
        val pending = dao.pendingStatuses().associate { it.taskId to it.status }   // latest wins: insertion order
        dao.deleteTasksOf(teamId)
        dao.upsertTasks(
            tasks.map { task ->
                val waiting = pending[task.id]
                (if (waiting != null) task.copy(status = waiting) else task).toEntity()
            }
        )
    }

    /** Updates a single task after an edit or a status change. */
    suspend fun saveTask(task: TaskDto) = dao.upsertTasks(listOf(task.toEntity()))

    /** Queues a status change made offline. */
    suspend fun queueStatus(taskId: Int, status: String) =
        dao.addPending(PendingStatus(taskId = taskId, status = status, createdAt = System.currentTimeMillis()))

    suspend fun pendingStatuses(): List<PendingStatus> = dao.pendingStatuses()

    suspend fun pendingCount(): Int = dao.pendingCount()

    suspend fun removePending(id: Long) = dao.removePending(id)

    /** Called on logout so the next user never sees this user's data or changes. */
    suspend fun clear() = db.withTransaction {
        dao.deleteAllTasks()
        dao.deleteAllTeams()
        dao.deleteAllPending()
    }

    private fun CachedTeam.toDto() = TeamDto(id, name, description, ownerId, membersCount, myRole)
    private fun TeamDto.toEntity() = CachedTeam(id, name, description, ownerId, membersCount, myRole)

    private fun CachedTask.toDto() =
        TaskDto(id, teamId, title, description, category, priority, status, dueDate, assigneeId)

    private fun TaskDto.toEntity() =
        CachedTask(id, teamId, title, description, category, priority, status, dueDate, assigneeId)
}

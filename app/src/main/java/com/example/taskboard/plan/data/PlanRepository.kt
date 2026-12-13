package com.example.taskboard.plan.data

import androidx.room.withTransaction
import com.example.taskboard.Category
import com.example.taskboard.Priority
import com.example.taskboard.TaskStatus
import com.example.taskboard.plan.ActivityItem
import com.example.taskboard.plan.ActivityKind
import com.example.taskboard.plan.PlanItem
import com.example.taskboard.plan.PlanTask
import com.example.taskboard.plan.Workflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

data class DraftTask(
    val title: String,
    val notes: String,
    val category: Category,
    val priority: Priority,
    val minutes: Int,
    val prerequisites: Set<Long>
)

data class FormSnapshot(val task: PlanTask?, val prerequisiteIds: Set<Long>, val candidates: List<PlanTask>)

sealed interface StatusOutcome {
    data class Changed(val title: String, val to: TaskStatus, val activityId: Long) : StatusOutcome
    data class Rejected(val reason: String) : StatusOutcome
}

/**
 * The only class that talks to Room for the study plan. Every write that touches several tables runs in one
 * transaction and is recorded in the activity history. Screens observe the Flows, so a change made on one screen
 * shows up on all other screens without any manual refresh.
 */
class PlanRepository(
    private val db: PlanDatabase,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val tasks = db.tasks()
    private val activity = db.activity()

    /** One-off messages for other screens (for example "Task created" after the form closes). */
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val items: Flow<List<PlanItem>> = combine(tasks.observeAll(), tasks.observeLinks()) { entities, links ->
        val byId = entities.associate { it.id to it.toModel() }
        val prerequisites = links.groupBy({ it.taskId }, { it.prerequisiteId })
        val dependents = links.groupBy({ it.prerequisiteId }, { it.taskId })
        entities.map { e ->
            PlanItem(
                task = byId.getValue(e.id),
                prerequisites = prerequisites[e.id].orEmpty().mapNotNull { byId[it] },
                dependents = dependents[e.id].orEmpty().mapNotNull { byId[it] }
            )
        }
    }

    val history: Flow<List<ActivityItem>> = activity.observeRecent().map { list -> list.map { it.toModel() } }

    fun observeItem(id: Long): Flow<PlanItem?> = items.map { list -> list.firstOrNull { it.task.id == id } }

    suspend fun loadForm(id: Long?): FormSnapshot? {
        val all = tasks.all().map { it.toModel() }
        if (id != null && all.none { it.id == id }) return null
        val graph = graph()
        val excluded = if (id == null) emptySet() else Workflow.dependentsOf(id, graph) + id
        return FormSnapshot(
            task = id?.let { i -> all.first { it.id == i } },
            prerequisiteIds = id?.let { graph[it] }.orEmpty(),
            candidates = all.filter { it.id !in excluded }.sortedBy { it.title.lowercase() }
        )
    }

    suspend fun create(draft: DraftTask): Long {
        val id = db.withTransaction {
            val time = now()
            val newId = tasks.insert(
                PlanTaskEntity(
                    title = draft.title, notes = draft.notes, category = draft.category, priority = draft.priority,
                    status = TaskStatus.BACKLOG, estimateMinutes = draft.minutes, createdAt = time, updatedAt = time
                )
            )
            tasks.addLinks(draft.prerequisites.map { PrerequisiteEntity(newId, it) })
            log(ActivityKind.CREATED, newId, draft.title, draft.category.label)
            newId
        }
        _events.tryEmit("Task created")
        return id
    }

    /** Returns an error message, or null when saved. */
    suspend fun update(id: Long, draft: DraftTask): String? {
        val error = db.withTransaction<String?> {
            val existing = tasks.get(id) ?: return@withTransaction "Task not found"
            if (Workflow.wouldCreateCycle(id, draft.prerequisites, graph())) {
                return@withTransaction "These prerequisites would create a loop"
            }
            val changed = buildList {
                if (existing.title != draft.title) add("title")
                if (existing.notes != draft.notes) add("notes")
                if (existing.category != draft.category) add("topic")
                if (existing.priority != draft.priority) add("priority")
                if (existing.estimateMinutes != draft.minutes) add("estimate")
                if (prerequisiteIds(id) != draft.prerequisites) add("prerequisites")
            }
            tasks.update(
                existing.copy(
                    title = draft.title, notes = draft.notes, category = draft.category, priority = draft.priority,
                    estimateMinutes = draft.minutes, updatedAt = now()
                )
            )
            tasks.clearPrerequisites(id)
            tasks.addLinks(draft.prerequisites.map { PrerequisiteEntity(id, it) })
            if (changed.isNotEmpty()) log(ActivityKind.EDITED, id, draft.title, "Changed: ${changed.joinToString()}")
            null
        }
        if (error == null) _events.tryEmit("Changes saved")
        return error
    }

    suspend fun changeStatus(id: Long, target: TaskStatus): StatusOutcome = db.withTransaction {
        val entity = tasks.get(id) ?: return@withTransaction StatusOutcome.Rejected("Task not found")
        val unfinished = tasks.prerequisiteTasks(id).filter { it.status != TaskStatus.DONE }.map { it.toModel() }
        val reason = Workflow.rejection(entity.status, target, unfinished)
        if (reason != null) return@withTransaction StatusOutcome.Rejected(reason)
        tasks.setStatus(id, target, now())
        val logId = log(
            Workflow.activityFor(entity.status, target), id, entity.title,
            "${entity.status.label} → ${target.label}", previous = entity.status
        )
        StatusOutcome.Changed(entity.title, target, logId)
    }

    /** Undo of a logged status change: moves the task back to the status it had before. */
    suspend fun undo(activityId: Long): String? = db.withTransaction<String?> {
        val entry = activity.get(activityId) ?: return@withTransaction "Nothing to undo"
        val previous = entry.previousStatus ?: return@withTransaction "This step cannot be undone"
        val taskId = entry.taskId ?: return@withTransaction "This step cannot be undone"
        val task = tasks.get(taskId) ?: return@withTransaction "The task no longer exists"
        if (task.status == previous) return@withTransaction "Already ${previous.label}"
        tasks.setStatus(taskId, previous, now())
        log(ActivityKind.UNDONE, taskId, task.title, "Back to ${previous.label}")
        null
    }

    /** Returns an error message, or null when deleted. Dependency rows are removed by the foreign keys. */
    suspend fun delete(id: Long): String? {
        val error = db.withTransaction<String?> {
            val entity = tasks.get(id) ?: return@withTransaction "Task not found"
            tasks.delete(id)
            log(ActivityKind.DELETED, null, entity.title, entity.category.label)
            null
        }
        if (error == null) _events.tryEmit("Task deleted")
        return error
    }

    suspend fun clearHistory() = activity.clear()

    /** First launch only: a small learning path with prerequisites. */
    suspend fun seedIfEmpty() = db.withTransaction {
        if (tasks.count() > 0) return@withTransaction
        val dockerfile = seed("Write a multi-stage Dockerfile", Category.DOCKER, Priority.MEDIUM, TaskStatus.DONE, 30)
        val compose = seed("Docker Compose: networks and volumes", Category.DOCKER, Priority.MEDIUM, TaskStatus.IN_PROGRESS, 45, dockerfile)
        val deploy = seed("Deploy an app with Deployment + Service", Category.KUBERNETES, Priority.HIGH, TaskStatus.BACKLOG, 60, compose)
        seed("etcd backup and restore", Category.KUBERNETES, Priority.HIGH, TaskStatus.BACKLOG, 60, deploy)
        seed("Troubleshoot CrashLoopBackOff", Category.KUBERNETES, Priority.MEDIUM, TaskStatus.BACKLOG, 45, deploy)
        val modules = seed("Terraform modules and variables", Category.TERRAFORM, Priority.MEDIUM, TaskStatus.DONE, 40)
        seed("Terraform remote state in S3", Category.TERRAFORM, Priority.HIGH, TaskStatus.BACKLOG, 50, modules)
        seed("Design a VPC with public/private subnets", Category.AWS, Priority.HIGH, TaskStatus.BACKLOG, 60)
        Unit
    }

    // ------------------------------------------------------------------ helpers

    private suspend fun seed(
        title: String, category: Category, priority: Priority, status: TaskStatus, minutes: Int, vararg prerequisites: Long
    ): Long {
        val time = now()
        val id = tasks.insert(
            PlanTaskEntity(
                title = title, notes = "", category = category, priority = priority, status = status,
                estimateMinutes = minutes, createdAt = time, updatedAt = time
            )
        )
        tasks.addLinks(prerequisites.map { PrerequisiteEntity(id, it) })
        log(ActivityKind.CREATED, id, title, category.label)
        return id
    }

    private suspend fun graph(): Map<Long, Set<Long>> =
        tasks.allLinks().groupBy({ it.taskId }, { it.prerequisiteId }).mapValues { it.value.toSet() }

    private suspend fun prerequisiteIds(id: Long): Set<Long> =
        tasks.allLinks().filter { it.taskId == id }.map { it.prerequisiteId }.toSet()

    private suspend fun log(
        kind: ActivityKind, taskId: Long?, title: String, details: String, previous: TaskStatus? = null
    ): Long = activity.insert(
        ActivityEntity(timestamp = now(), kind = kind, taskId = taskId, taskTitle = title, details = details, previousStatus = previous)
    )
}

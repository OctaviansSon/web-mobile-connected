package com.example.taskboard.plan

import com.example.taskboard.Category
import com.example.taskboard.Priority
import com.example.taskboard.TaskStatus

/** Kinds of entries in the activity history. */
enum class ActivityKind(val label: String) {
    CREATED("Created"), EDITED("Edited"), STARTED("Started"), COMPLETED("Completed"),
    REOPENED("Reopened"), PAUSED("Moved back to backlog"), UNDONE("Undone"), DELETED("Deleted")
}

data class PlanTask(
    val id: Long,
    val title: String,
    val notes: String,
    val category: Category,
    val priority: Priority,
    val status: TaskStatus,
    val estimateMinutes: Int,
    val updatedAt: Long
)

/** A task with its prerequisites (must be done first) and dependents (waiting for it). */
data class PlanItem(val task: PlanTask, val prerequisites: List<PlanTask>, val dependents: List<PlanTask>) {
    val unfinishedPrerequisites: List<PlanTask> get() = prerequisites.filter { it.status != TaskStatus.DONE }
    val isBlocked: Boolean get() = task.status != TaskStatus.DONE && unfinishedPrerequisites.isNotEmpty()
}

data class ActivityItem(
    val id: Long,
    val timestamp: Long,
    val kind: ActivityKind,
    val taskId: Long?,
    val taskTitle: String,
    val details: String,
    val previousStatus: TaskStatus?   // not null = this step can be undone
)

/**
 * Workflow rules (pure functions, unit-tested):
 *   Backlog -> In progress -> Done, and back: In progress -> Backlog, Done -> In progress.
 * Starting or completing a task needs all prerequisites to be Done.
 */
object Workflow {

    fun allowedTargets(from: TaskStatus): List<TaskStatus> = when (from) {
        TaskStatus.BACKLOG -> listOf(TaskStatus.IN_PROGRESS)
        TaskStatus.IN_PROGRESS -> listOf(TaskStatus.DONE, TaskStatus.BACKLOG)
        TaskStatus.DONE -> listOf(TaskStatus.IN_PROGRESS)
    }

    /** The natural next step used by the quick action on a card. */
    fun quickTarget(from: TaskStatus): TaskStatus = when (from) {
        TaskStatus.BACKLOG -> TaskStatus.IN_PROGRESS
        TaskStatus.IN_PROGRESS -> TaskStatus.DONE
        TaskStatus.DONE -> TaskStatus.IN_PROGRESS
    }

    fun actionLabel(from: TaskStatus, to: TaskStatus): String = when (activityFor(from, to)) {
        ActivityKind.COMPLETED -> "Complete"
        ActivityKind.REOPENED -> "Reopen"
        ActivityKind.STARTED -> "Start"
        else -> "Back to backlog"
    }

    fun activityFor(from: TaskStatus, to: TaskStatus): ActivityKind = when {
        to == TaskStatus.DONE -> ActivityKind.COMPLETED
        from == TaskStatus.DONE -> ActivityKind.REOPENED
        from == TaskStatus.BACKLOG -> ActivityKind.STARTED
        else -> ActivityKind.PAUSED
    }

    /** Returns null when the move is allowed, otherwise the reason to show the user. */
    fun rejection(from: TaskStatus, to: TaskStatus, unfinishedPrerequisites: List<PlanTask>): String? {
        if (to !in allowedTargets(from)) return "Cannot move from ${from.label} to ${to.label}"
        val needsPrerequisites = to == TaskStatus.DONE || (from == TaskStatus.BACKLOG && to == TaskStatus.IN_PROGRESS)
        if (needsPrerequisites && unfinishedPrerequisites.isNotEmpty()) {
            return "Blocked by: " + unfinishedPrerequisites.joinToString { it.title } + ". Finish them first."
        }
        return null
    }

    /** graph: task id -> ids of its prerequisites. Returns all tasks that depend on [taskId], directly or through a chain. */
    fun dependentsOf(taskId: Long, graph: Map<Long, Set<Long>>): Set<Long> {
        val result = mutableSetOf<Long>()
        var changed = true
        while (changed) {
            changed = false
            for ((id, prerequisites) in graph) {
                if (id !in result && (taskId in prerequisites || prerequisites.any { it in result })) {
                    result += id
                    changed = true
                }
            }
        }
        return result
    }

    fun wouldCreateCycle(taskId: Long, prerequisites: Set<Long>, graph: Map<Long, Set<Long>>): Boolean {
        if (taskId in prerequisites) return true
        val dependents = dependentsOf(taskId, graph)
        return prerequisites.any { it in dependents }
    }
}

/** Validation of the create / edit form. */
object PlanValidator {
    const val TITLE_MIN = 3
    const val TITLE_MAX = 60
    const val NOTES_MAX = 300
    const val ESTIMATE_MIN = 5
    const val ESTIMATE_MAX = 600

    data class Result(val errors: Map<String, String>, val minutes: Int?) {
        val isValid: Boolean get() = errors.isEmpty()
    }

    fun validate(title: String, notes: String, estimate: String): Result {
        val errors = mutableMapOf<String, String>()
        val t = title.trim()
        when {
            t.isEmpty() -> errors["title"] = "Title is required"
            t.length < TITLE_MIN -> errors["title"] = "At least $TITLE_MIN characters"
            t.length > TITLE_MAX -> errors["title"] = "At most $TITLE_MAX characters"
        }
        if (notes.trim().length > NOTES_MAX) errors["notes"] = "At most $NOTES_MAX characters"
        val minutes = estimate.trim().toIntOrNull()
        when {
            estimate.isBlank() -> errors["estimate"] = "Estimate is required"
            minutes == null -> errors["estimate"] = "Enter a whole number of minutes"
            minutes < ESTIMATE_MIN || minutes > ESTIMATE_MAX -> errors["estimate"] = "Between $ESTIMATE_MIN and $ESTIMATE_MAX minutes"
        }
        return Result(errors, minutes)
    }
}

package com.example.taskboard.plan

import com.example.taskboard.Category
import com.example.taskboard.Priority
import com.example.taskboard.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanRulesTest {

    private fun task(id: Long, status: TaskStatus = TaskStatus.BACKLOG) =
        PlanTask(id, "task $id", "", Category.DOCKER, Priority.MEDIUM, status, 30, 0L)

    @Test fun forwardTransitions_areAllowedWhenNoBlockers() {
        assertNull(Workflow.rejection(TaskStatus.BACKLOG, TaskStatus.IN_PROGRESS, emptyList()))
        assertNull(Workflow.rejection(TaskStatus.IN_PROGRESS, TaskStatus.DONE, emptyList()))
    }

    @Test fun skippingAStage_isRejected() {
        assertNotNull(Workflow.rejection(TaskStatus.BACKLOG, TaskStatus.DONE, emptyList()))
    }

    @Test fun startingOrCompleting_isBlockedByUnfinishedPrerequisites() {
        val blockers = listOf(task(1))
        val reason = Workflow.rejection(TaskStatus.BACKLOG, TaskStatus.IN_PROGRESS, blockers)
        assertTrue(reason!!.startsWith("Blocked by: task 1"))
        assertNotNull(Workflow.rejection(TaskStatus.IN_PROGRESS, TaskStatus.DONE, blockers))
    }

    @Test fun stepBackAndReopen_ignorePrerequisites() {
        val blockers = listOf(task(1))
        assertNull(Workflow.rejection(TaskStatus.IN_PROGRESS, TaskStatus.BACKLOG, blockers))
        assertNull(Workflow.rejection(TaskStatus.DONE, TaskStatus.IN_PROGRESS, blockers))
    }

    @Test fun activityKind_matchesTheTransition() {
        assertEquals(ActivityKind.STARTED, Workflow.activityFor(TaskStatus.BACKLOG, TaskStatus.IN_PROGRESS))
        assertEquals(ActivityKind.COMPLETED, Workflow.activityFor(TaskStatus.IN_PROGRESS, TaskStatus.DONE))
        assertEquals(ActivityKind.REOPENED, Workflow.activityFor(TaskStatus.DONE, TaskStatus.IN_PROGRESS))
    }

    @Test fun dependents_followChainsTransitively() {
        // 3 needs 2, 2 needs 1
        val graph = mapOf(2L to setOf(1L), 3L to setOf(2L))
        assertEquals(setOf(2L, 3L), Workflow.dependentsOf(1L, graph))
        assertEquals(setOf(3L), Workflow.dependentsOf(2L, graph))
    }

    @Test fun cycles_arePreventedBeforeSaving() {
        val graph = mapOf(2L to setOf(1L))
        assertTrue(Workflow.wouldCreateCycle(1L, setOf(2L), graph))   // 1 needs 2 which needs 1
        assertTrue(Workflow.wouldCreateCycle(1L, setOf(1L), graph))   // self dependency
        assertFalse(Workflow.wouldCreateCycle(3L, setOf(1L), graph))
    }

    @Test fun actionLabels_areReadable() {
        assertEquals("Start", Workflow.actionLabel(TaskStatus.BACKLOG, TaskStatus.IN_PROGRESS))
        assertEquals("Complete", Workflow.actionLabel(TaskStatus.IN_PROGRESS, TaskStatus.DONE))
        assertEquals("Back to backlog", Workflow.actionLabel(TaskStatus.IN_PROGRESS, TaskStatus.BACKLOG))
    }

    @Test fun validator_titleAndEstimate() {
        assertEquals("Title is required", PlanValidator.validate("  ", "", "30").errors["title"])
        assertEquals("At least 3 characters", PlanValidator.validate("ab", "", "30").errors["title"])
        assertEquals("Enter a whole number of minutes", PlanValidator.validate("Valid title", "", "abc").errors["estimate"])
        assertEquals("Between 5 and 600 minutes", PlanValidator.validate("Valid title", "", "2").errors["estimate"])
        val ok = PlanValidator.validate("Valid title", "notes", "45")
        assertTrue(ok.isValid)
        assertEquals(45, ok.minutes)
    }

    @Test fun validator_notesLimit() {
        assertNotNull(PlanValidator.validate("Valid title", "x".repeat(301), "30").errors["notes"])
    }
}

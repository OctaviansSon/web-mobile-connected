package com.example.taskboard.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPolicyTest {

    private val day = ReminderPolicy.REPEAT_AFTER_MILLIS

    @Test
    fun message_uses_singular_and_plural() {
        assertEquals("1 task is past its due date", ReminderPolicy.overdueMessage(1))
        assertEquals("3 tasks are past their due date", ReminderPolicy.overdueMessage(3))
    }

    @Test
    fun nothing_overdue_never_notifies() {
        assertFalse(ReminderPolicy.shouldNotify(count = 0, lastCount = 2, lastNotifiedAtMillis = 0, nowMillis = 10 * day))
    }

    @Test
    fun new_overdue_task_notifies_immediately() {
        assertTrue(ReminderPolicy.shouldNotify(count = 2, lastCount = 1, lastNotifiedAtMillis = 1_000, nowMillis = 1_001))
    }

    @Test
    fun unchanged_count_notifies_only_after_a_day() {
        assertFalse(ReminderPolicy.shouldNotify(count = 2, lastCount = 2, lastNotifiedAtMillis = 0, nowMillis = day - 1))
        assertTrue(ReminderPolicy.shouldNotify(count = 2, lastCount = 2, lastNotifiedAtMillis = 0, nowMillis = day))
    }
}

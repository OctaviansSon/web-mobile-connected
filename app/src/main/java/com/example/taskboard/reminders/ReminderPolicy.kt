package com.example.taskboard.reminders

import java.util.concurrent.TimeUnit

/** Pure rules for the overdue reminder, kept free of Android types so they can be unit tested. */
object ReminderPolicy {
    /** Repeat the same reminder at most once a day. */
    val REPEAT_AFTER_MILLIS: Long = TimeUnit.HOURS.toMillis(24)

    fun overdueMessage(count: Int): String =
        if (count == 1) "1 task is past its due date" else "$count tasks are past their due date"

    /**
     * Notify when there is something overdue and either the number changed since the last notification,
     * or the last notification is older than [REPEAT_AFTER_MILLIS].
     */
    fun shouldNotify(count: Int, lastCount: Int, lastNotifiedAtMillis: Long, nowMillis: Long): Boolean =
        count > 0 && (count != lastCount || nowMillis - lastNotifiedAtMillis >= REPEAT_AFTER_MILLIS)
}

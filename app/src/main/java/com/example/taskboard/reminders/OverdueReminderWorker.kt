package com.example.taskboard.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.ListenableWorker.Result
import com.example.taskboard.PlannerApp
import com.example.taskboard.data.AppResult
import com.example.taskboard.isOverdue

/**
 * Background check of the user's teams for tasks past their due date.
 * Runs only when the network is connected (see [ReminderScheduler]); retries network errors with backoff.
 */
class OverdueReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as PlannerApp
        if (app.session.token == null) return Result.success()   // signed out: nothing to remind about

        return when (val result = app.repository.openTasksForReminders()) {
            is AppResult.Ok -> {
                val overdue = result.value.count { it.isOverdue() }
                val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val lastCount = prefs.getInt(KEY_COUNT, 0)
                val lastAt = prefs.getLong(KEY_AT, 0L)
                val now = System.currentTimeMillis()
                if (ReminderPolicy.shouldNotify(overdue, lastCount, lastAt, now)) {
                    DeadlineNotifier.showOverdue(applicationContext, overdue)
                    prefs.edit().putInt(KEY_COUNT, overdue).putLong(KEY_AT, now).apply()
                } else if (overdue == 0) {
                    prefs.edit().putInt(KEY_COUNT, 0).apply()   // cleared: the next overdue task notifies again
                }
                Result.success()
            }
            is AppResult.Err -> when {
                result.code == 401 -> Result.success()          // session expired; the app asks to sign in again
                result.code == 0 && runAttemptCount < MAX_ATTEMPTS -> Result.retry()   // no network answer: retry
                else -> Result.failure()
            }
        }
    }

    companion object {
        const val PREFS = "reminder_state"
        const val KEY_COUNT = "last_count"
        const val KEY_AT = "last_at"
        const val MAX_ATTEMPTS = 3
    }
}

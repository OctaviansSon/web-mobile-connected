package com.example.taskboard.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.taskboard.PlannerApp
import com.example.taskboard.StatusBody
import com.example.taskboard.data.AppResult
import java.util.concurrent.TimeUnit

/**
 * Sends the status changes that were made offline, oldest first.
 *  - no network (code 0): retry later with backoff, keep the queue as it is;
 *  - session expired (401): stop, the queue is cleared when the session ends;
 *  - the server rejected the change (404, 403, 422 ...): drop that one change so it cannot block the queue.
 */
class StatusSyncWorker(appContext: android.content.Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as PlannerApp
        if (app.session.token == null) return Result.success()

        for (op in app.cache.pendingStatuses()) {
            when (val result = app.repository.call { moveTask(op.taskId, StatusBody(op.status)) }) {
                is AppResult.Ok -> {
                    app.cache.saveTask(result.value)   // the server's version wins
                    app.cache.removePending(op.id)
                }
                is AppResult.Err -> when {
                    result.code == 0 ->
                        return if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
                    result.code == 401 -> return Result.success()
                    else -> app.cache.removePending(op.id)
                }
            }
        }
        return Result.success()
    }

    companion object {
        const val MAX_ATTEMPTS = 5
    }
}

object StatusSyncScheduler {
    const val WORK_NAME = "status-sync"

    /** Runs once the network is connected. Safe to call again: the worker reads the whole queue. */
    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<StatusSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

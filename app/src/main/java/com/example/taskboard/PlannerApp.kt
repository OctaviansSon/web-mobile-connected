package com.example.taskboard

import android.app.Application
import com.example.taskboard.cache.CacheDatabase
import com.example.taskboard.cache.RemoteCache
import com.example.taskboard.data.Repository
import com.example.taskboard.data.SessionStore
import com.example.taskboard.plan.data.PlanDatabase
import com.example.taskboard.plan.data.PlanRepository
import com.example.taskboard.reminders.ReminderScheduler
import com.example.taskboard.sync.StatusSyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Application object = tiny dependency container: network session + repository, and the Room study plan. */
class PlannerApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var session: SessionStore
        private set
    lateinit var repository: Repository
        private set
    lateinit var planRepository: PlanRepository
        private set
    lateinit var cache: RemoteCache
        private set

    override fun onCreate() {
        super.onCreate()
        session = SessionStore(this)
        repository = Repository(session)
        planRepository = PlanRepository(PlanDatabase.create(this))
        cache = RemoteCache(CacheDatabase.create(this))
        ReminderScheduler.schedule(this)
        // changes made offline in a previous session are sent as soon as the network allows
        appScope.launch {
            if (cache.pendingCount() > 0) StatusSyncScheduler.enqueue(this@PlannerApp)
        }
    }
}

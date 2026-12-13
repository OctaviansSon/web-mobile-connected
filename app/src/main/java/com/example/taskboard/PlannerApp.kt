package com.example.taskboard

import android.app.Application
import com.example.taskboard.data.Repository
import com.example.taskboard.data.SessionStore
import com.example.taskboard.plan.data.PlanDatabase
import com.example.taskboard.plan.data.PlanRepository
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

    override fun onCreate() {
        super.onCreate()
        session = SessionStore(this)
        repository = Repository(session)
        planRepository = PlanRepository(PlanDatabase.create(this))
        appScope.launch { planRepository.seedIfEmpty() }   // first launch only, data is kept in plan.db
    }
}

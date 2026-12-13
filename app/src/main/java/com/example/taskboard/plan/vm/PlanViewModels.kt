package com.example.taskboard.plan.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.taskboard.Category
import com.example.taskboard.Priority
import com.example.taskboard.TaskStatus
import com.example.taskboard.plan.ActivityItem
import com.example.taskboard.plan.PlanItem
import com.example.taskboard.plan.PlanValidator
import com.example.taskboard.plan.Workflow
import com.example.taskboard.plan.data.DraftTask
import com.example.taskboard.plan.data.PlanRepository
import com.example.taskboard.plan.data.StatusOutcome
import com.example.taskboard.plan.PlanTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One message for the Snackbar. [undoActivityId] = the action that can be undone from the Snackbar. */
data class FeedbackMessage(val text: String, val undoActivityId: Long? = null)

// ------------------------------------------------------------------ list

data class PlanListUi(
    val loading: Boolean = true,
    val items: List<PlanItem> = emptyList(),   // after search and filters
    val total: Int = 0,                        // before search and filters
    val query: String = "",
    val status: TaskStatus? = null,
    val category: Category? = null,
    val message: FeedbackMessage? = null
) {
    val filtersActive: Boolean get() = query.isNotBlank() || status != null || category != null
}

class PlanListViewModel(private val repo: PlanRepository) : ViewModel() {

    private val query = MutableStateFlow("")
    private val status = MutableStateFlow<TaskStatus?>(null)
    private val category = MutableStateFlow<Category?>(null)
    private val message = MutableStateFlow<FeedbackMessage?>(null)

    val state: StateFlow<PlanListUi> = combine(repo.items, query, status, category, message) { items, q, s, c, m ->
        PlanListUi(
            loading = false,
            items = items.filter { item ->
                item.task.title.contains(q.trim(), ignoreCase = true) &&
                    (s == null || item.task.status == s) &&
                    (c == null || item.task.category == c)
            },
            total = items.size,
            query = q, status = s, category = c, message = m
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanListUi())

    init {
        // messages from other screens (task created, edited, deleted) appear here too
        viewModelScope.launch { repo.events.collect { message.value = FeedbackMessage(it) } }
    }

    fun onQuery(value: String) = query.update { value }
    fun onStatus(value: TaskStatus?) = status.update { value }
    fun onCategory(value: Category?) = category.update { value }
    fun clearFilters() {
        query.value = ""; status.value = null; category.value = null
    }

    fun advance(item: PlanItem) {
        viewModelScope.launch {
            message.value = when (val r = repo.changeStatus(item.task.id, Workflow.quickTarget(item.task.status))) {
                is StatusOutcome.Changed -> FeedbackMessage("\"${r.title}\" is now ${r.to.label}", r.activityId)
                is StatusOutcome.Rejected -> FeedbackMessage(r.reason)
            }
        }
    }

    fun undo(activityId: Long) {
        viewModelScope.launch {
            message.value = FeedbackMessage(repo.undo(activityId) ?: "Undone")
        }
    }

    fun messageShown() = message.update { null }
}

// ------------------------------------------------------------------ detail

data class PlanDetailUi(val loading: Boolean = true, val item: PlanItem? = null, val message: FeedbackMessage? = null)

class PlanDetailViewModel(private val repo: PlanRepository, private val id: Long) : ViewModel() {

    private val message = MutableStateFlow<FeedbackMessage?>(null)

    /** item == null after loading means the task does not exist (for example it was deleted). */
    val state: StateFlow<PlanDetailUi> = combine(repo.observeItem(id), message) { item, m ->
        PlanDetailUi(loading = false, item = item, message = m)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanDetailUi())

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    fun transition(target: TaskStatus) {
        viewModelScope.launch {
            message.value = when (val r = repo.changeStatus(id, target)) {
                is StatusOutcome.Changed -> FeedbackMessage("Now ${r.to.label}", r.activityId)
                is StatusOutcome.Rejected -> FeedbackMessage(r.reason)
            }
        }
    }

    fun undo(activityId: Long) {
        viewModelScope.launch { message.value = FeedbackMessage(repo.undo(activityId) ?: "Undone") }
    }

    /** Called after the user confirmed the delete dialog. */
    fun delete() {
        viewModelScope.launch {
            val error = repo.delete(id)
            if (error == null) _deleted.value = true else message.value = FeedbackMessage(error)
        }
    }

    fun messageShown() = message.update { null }
}

// ------------------------------------------------------------------ create / edit form

data class FormUi(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val notFound: Boolean = false,
    val title: String = "",
    val notes: String = "",
    val estimate: String = "30",
    val category: Category = Category.OTHER,
    val priority: Priority = Priority.MEDIUM,
    val prerequisites: Set<Long> = emptySet(),
    val candidates: List<PlanTask> = emptyList(),   // tasks that may be chosen (no loops)
    val errors: Map<String, String> = emptyMap(),
    val showErrors: Boolean = false,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val error: String? = null
)

class PlanFormViewModel(private val repo: PlanRepository, private val id: Long?) : ViewModel() {

    private val _state = MutableStateFlow(FormUi(isNew = id == null))
    val state: StateFlow<FormUi> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val snapshot = repo.loadForm(id)
            if (id != null && snapshot == null) {
                _state.update { it.copy(loading = false, notFound = true) }
            } else if (snapshot != null) {
                val t = snapshot.task
                _state.update {
                    it.copy(
                        loading = false,
                        title = t?.title ?: "",
                        notes = t?.notes ?: "",
                        estimate = (t?.estimateMinutes ?: 30).toString(),
                        category = t?.category ?: Category.OTHER,
                        priority = t?.priority ?: Priority.MEDIUM,
                        prerequisites = snapshot.prerequisiteIds,
                        candidates = snapshot.candidates
                    )
                }
            }
        }
    }

    /** Every change re-validates the form once the user has pressed Save (errors update while typing). */
    private fun edit(change: (FormUi) -> FormUi) = _state.update { current ->
        val next = change(current)
        if (next.showErrors) next.copy(errors = PlanValidator.validate(next.title, next.notes, next.estimate).errors) else next
    }

    fun onTitle(value: String) = edit { it.copy(title = value) }
    fun onNotes(value: String) = edit { it.copy(notes = value) }
    fun onEstimate(value: String) = edit { it.copy(estimate = value.filter { c -> c.isDigit() }.take(4)) }
    fun onCategory(value: Category) = edit { it.copy(category = value) }
    fun onPriority(value: Priority) = edit { it.copy(priority = value) }
    fun togglePrerequisite(taskId: Long) = edit {
        it.copy(prerequisites = if (taskId in it.prerequisites) it.prerequisites - taskId else it.prerequisites + taskId)
    }

    fun save() {
        val s = _state.value
        if (s.saving || s.loading) return
        val validation = PlanValidator.validate(s.title, s.notes, s.estimate)
        val minutes = validation.minutes
        if (!validation.isValid || minutes == null) {
            _state.update { it.copy(errors = validation.errors, showErrors = true) }
            return
        }
        val draft = DraftTask(s.title.trim(), s.notes.trim(), s.category, s.priority, minutes, s.prerequisites)
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val error = if (id == null) {
                repo.create(draft); null
            } else {
                repo.update(id, draft)
            }
            _state.update {
                if (error == null) it.copy(saving = false, saved = true)
                else it.copy(saving = false, error = error)
            }
        }
    }
}

// ------------------------------------------------------------------ history

data class HistoryUi(val loading: Boolean = true, val entries: List<ActivityItem> = emptyList(), val message: FeedbackMessage? = null)

class HistoryViewModel(private val repo: PlanRepository) : ViewModel() {

    private val message = MutableStateFlow<FeedbackMessage?>(null)

    val state: StateFlow<HistoryUi> = combine(repo.history, message) { entries, m ->
        HistoryUi(loading = false, entries = entries, message = m)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUi())

    fun undo(activityId: Long) {
        viewModelScope.launch { message.value = FeedbackMessage(repo.undo(activityId) ?: "Undone") }
    }

    fun clear() {
        viewModelScope.launch {
            repo.clearHistory()
            message.value = FeedbackMessage("History cleared")
        }
    }

    fun messageShown() = message.update { null }
}

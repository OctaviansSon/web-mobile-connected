@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.taskboard.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.taskboard.Category
import com.example.taskboard.Priority
import com.example.taskboard.TaskStatus
import com.example.taskboard.plan.ActivityItem
import com.example.taskboard.plan.PlanItem
import com.example.taskboard.plan.PlanTask
import com.example.taskboard.plan.Workflow
import com.example.taskboard.plan.vm.FeedbackMessage
import com.example.taskboard.plan.vm.FormUi
import com.example.taskboard.plan.vm.HistoryUi
import com.example.taskboard.plan.vm.PlanDetailUi
import com.example.taskboard.plan.vm.PlanListUi
import com.example.taskboard.ui.color
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun timeText(millis: Long): String = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(millis))

/** Shows the message as a Snackbar; the "Undo" action (if any) calls [onUndo]. */
@Composable
private fun FeedbackHost(message: FeedbackMessage?, onShown: () -> Unit, onUndo: (Long) -> Unit): SnackbarHostState {
    val host = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        val result = host.showSnackbar(m.text, actionLabel = if (m.undoActivityId != null) "Undo" else null)
        onShown()
        if (result == SnackbarResult.ActionPerformed && m.undoActivityId != null) onUndo(m.undoActivityId)
    }
    return host
}

@Composable
private fun StatusChip(status: TaskStatus, onClick: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    val (container, content) = when (status) {
        TaskStatus.BACKLOG -> cs.surfaceVariant to cs.onSurfaceVariant
        TaskStatus.IN_PROGRESS -> cs.tertiaryContainer to cs.onTertiaryContainer
        TaskStatus.DONE -> cs.primaryContainer to cs.onPrimaryContainer
    }
    Surface(
        onClick = onClick ?: {},
        enabled = onClick != null,
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content
    ) {
        Text("● ${status.label}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun EmptyBox(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        if (actionLabel != null && onAction != null) Button(onClick = onAction) { Text(actionLabel) }
    }
}

// ------------------------------------------------------------------ list (LazyColumn with stable keys)

@Composable
fun PlanListScreen(
    state: PlanListUi,
    onQuery: (String) -> Unit,
    onStatus: (TaskStatus?) -> Unit,
    onCategory: (Category?) -> Unit,
    onClearFilters: () -> Unit,
    onAdvance: (PlanItem) -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onHistory: () -> Unit,
    onUndo: (Long) -> Unit,
    onMessageShown: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val host = FeedbackHost(state.message, onMessageShown, onUndo)
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Study plan") },
                actions = { TextButton(onClick = onHistory) { Text("History") } }
            )
        },
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(host) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) { Icon(Icons.Default.Add, contentDescription = "New task") }
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = state.query, onValueChange = onQuery, label = { Text("Search") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.status == null, onClick = { onStatus(null) }, label = { Text("All") })
                TaskStatus.values().forEach { s ->
                    FilterChip(selected = state.status == s, onClick = { onStatus(s) }, label = { Text(s.label) })
                }
            }
            if (state.filtersActive) {
                TextButton(onClick = onClearFilters) { Text("Clear filters") }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.total == 0 -> EmptyBox("No study tasks yet. Add your first one.", "Add task", onAdd)
                state.items.isEmpty() -> EmptyBox("Nothing matches the filters.", "Clear filters", onClearFilters)
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(state.items, key = { it.task.id }) { item ->
                        PlanCard(item, onOpen = { onOpen(item.task.id) }, onAdvance = { onAdvance(item) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanCard(item: PlanItem, onOpen: () -> Unit, onAdvance: () -> Unit) {
    val task = item.task
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(task.category.color()))
            Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (task.status == TaskStatus.DONE) TextDecoration.LineThrough else null
                )
                Text(
                    "${task.category.label} · ${task.estimateMinutes} min · ${task.priority.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                when {
                    item.isBlocked -> Text(
                        "🔒 Blocked by: " + item.unfinishedPrerequisites.joinToString { it.title },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    task.status == TaskStatus.BACKLOG -> Text(
                        "✓ Ready to start", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                    )
                }
                StatusChip(task.status, onClick = onAdvance)
            }
        }
    }
}

// ------------------------------------------------------------------ detail

@Composable
fun PlanDetailScreen(
    state: PlanDetailUi,
    onBack: () -> Unit,
    onTransition: (TaskStatus) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenTask: (Long) -> Unit,
    onUndo: (Long) -> Unit,
    onMessageShown: () -> Unit
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val host = FeedbackHost(state.message, onMessageShown, onUndo)
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Task") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        },
        snackbarHost = { SnackbarHost(host) }
    ) { padding ->
        val item = state.item
        when {
            state.loading -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            item == null -> Column(Modifier.padding(padding)) {
                EmptyBox("This task does not exist any more.", "Back to list", onBack)
            }
            else -> Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(item.task.title, style = MaterialTheme.typography.headlineSmall)
                if (item.task.notes.isNotBlank()) Text(item.task.notes, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${item.task.category.label} · ${item.task.priority.label} · ${item.task.estimateMinutes} min · updated ${timeText(item.task.updatedAt)}",
                    style = MaterialTheme.typography.labelMedium
                )
                StatusChip(item.task.status, onClick = null)

                if (item.isBlocked) {
                    Text(
                        "🔒 Blocked: finish these first — " + item.unfinishedPrerequisites.joinToString { it.title },
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Text("Stage", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Workflow.allowedTargets(item.task.status).forEach { target ->
                        Button(onClick = { onTransition(target) }) {
                            Text(Workflow.actionLabel(item.task.status, target))
                        }
                    }
                }

                DependencyList("Prerequisites", item.prerequisites, "Nothing required", onOpenTask)
                DependencyList("Unlocks", item.dependents, "No tasks depend on this one", onOpenTask)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Edit") }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Delete") }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this task?") },
            text = { Text("The task and its dependency links will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun DependencyList(title: String, tasks: List<PlanTask>, emptyText: String, onOpen: (Long) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    if (tasks.isEmpty()) {
        Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        tasks.forEach { t ->
            Card(onClick = { onOpen(t.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, modifier = Modifier.weight(1f))
                    Text(t.status.label, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ create / edit form

@Composable
fun PlanFormScreen(
    state: FormUi,
    onBack: () -> Unit,
    onTitle: (String) -> Unit,
    onNotes: (String) -> Unit,
    onEstimate: (String) -> Unit,
    onCategory: (Category) -> Unit,
    onPriority: (Priority) -> Unit,
    onTogglePrerequisite: (Long) -> Unit,
    onSave: () -> Unit
) {
    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (state.isNew) "New task" else "Edit task") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        when {
            state.loading -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.notFound -> Column(Modifier.padding(padding)) { EmptyBox("This task does not exist any more.", "Back", onBack) }
            else -> Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = state.title, onValueChange = onTitle, label = { Text("Title") },
                    singleLine = true, isError = state.errors.containsKey("title"),
                    supportingText = { state.errors["title"]?.let { Text(it) } ?: Text("3–60 characters") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.notes, onValueChange = onNotes, label = { Text("Notes") },
                    minLines = 2, isError = state.errors.containsKey("notes"),
                    supportingText = { Text(state.errors["notes"] ?: "Optional, up to 300 characters") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.estimate, onValueChange = onEstimate, label = { Text("Estimate (minutes)") },
                    singleLine = true, isError = state.errors.containsKey("estimate"),
                    supportingText = { Text(state.errors["estimate"] ?: "5–600 minutes") },
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Topic", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.values().forEach { c ->
                        FilterChip(selected = state.category == c, onClick = { onCategory(c) }, label = { Text(c.label) })
                    }
                }
                Text("Priority", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Priority.values().forEach { p ->
                        FilterChip(selected = state.priority == p, onClick = { onPriority(p) }, label = { Text(p.label) })
                    }
                }

                Text("Prerequisites (must be done first)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                if (state.candidates.isEmpty()) {
                    Text("No other tasks to choose from.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                state.candidates.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = t.id in state.prerequisites, onCheckedChange = { onTogglePrerequisite(t.id) })
                        Text(t.title, modifier = Modifier.weight(1f))
                    }
                }

                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                Button(
                    onClick = onSave,
                    enabled = !state.saving,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (state.isNew) "Create task" else "Save changes") }
            }
        }
    }
}

// ------------------------------------------------------------------ history with undo

@Composable
fun PlanHistoryScreen(
    state: HistoryUi,
    onBack: () -> Unit,
    onUndo: (Long) -> Unit,
    onClear: () -> Unit,
    onMessageShown: () -> Unit
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val host = FeedbackHost(state.message, onMessageShown, onUndo)
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("History") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { if (state.entries.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text("Clear") } }
            )
        },
        snackbarHost = { SnackbarHost(host) }
    ) { padding ->
        when {
            state.loading -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.entries.isEmpty() -> Column(Modifier.padding(padding)) {
                EmptyBox("No activity yet. Start a task and it will appear here.")
            }
            else -> LazyColumn(
                Modifier.padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(state.entries, key = { it.id }) { entry ->
                    HistoryRow(entry, onUndo)
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("All activity entries will be removed. Tasks are not affected.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; onClear() }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun HistoryRow(entry: ActivityItem, onUndo: (Long) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${entry.kind.label}: ${entry.taskTitle}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    entry.details.ifBlank { timeText(entry.timestamp) },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(timeText(entry.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (entry.previousStatus != null) {
                TextButton(onClick = { onUndo(entry.id) }) { Text("Undo") }
            }
        }
    }
}

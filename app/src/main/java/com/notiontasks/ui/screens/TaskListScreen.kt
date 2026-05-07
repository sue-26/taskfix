package com.notiontasks.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notiontasks.data.model.SourceType
import com.notiontasks.data.model.Task
import com.notiontasks.ui.MainUiState
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TaskListScreen(
    uiState: MainUiState,
    onToggleTask: (Task, Boolean) -> Unit,
    onUpdateDueDate: (Task, String?) -> Unit,
    onSyncClick: () -> Unit,
    onManageSources: () -> Unit,
    onViewSettings: () -> Unit,
    onAddTask: () -> Unit,
    onPropertyFilter: () -> Unit,
    onSignOut: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("All Tasks", style = MaterialTheme.typography.titleLarge)
                        if (uiState.lastSyncedAt != null) {
                            Text(
                                "Synced ${uiState.lastSyncedAt}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onSyncClick) {
                        if (uiState.isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Sync, contentDescription = "Sync")
                        }
                    }
                    IconButton(onClick = onViewSettings) {
                        Icon(Icons.Outlined.FilterList, contentDescription = "View Settings")
                    }
                    IconButton(onClick = onPropertyFilter) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Property Filter")
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Manage Sources") },
                                leadingIcon = { Icon(Icons.Outlined.Source, null) },
                                onClick = { showMenu = false; onManageSources() }
                            )
                            DropdownMenuItem(
                                text = { Text("Sign Out") },
                                leadingIcon = { Icon(Icons.Outlined.Logout, null) },
                                onClick = { showMenu = false; onSignOut() }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddTask,
                containerColor = MaterialTheme.colorScheme.onBackground,
                contentColor = MaterialTheme.colorScheme.background,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Task")
            }
        }
    ) { padding ->
        if (uiState.tasks.isEmpty() && !uiState.isSyncing) {
            EmptyState(modifier = Modifier.fillMaxSize().padding(padding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                uiState.groupedTasks.forEach { (group, tasks) ->
                    if (uiState.groupedTasks.size > 1) {
                        stickyHeader { GroupHeader(group, tasks.size) }
                    }
                    items(tasks, key = { it.id }) { task ->
                        TaskItem(
                            task = task,
                            showSourceName = uiState.viewSettings.showSourceName,
                            onToggle = { checked -> onToggleTask(task, checked) },
                            onUpdateDueDate = { newDate -> onUpdateDueDate(task, newDate) }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 56.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        )
                    }
                }
                item { Spacer(Modifier.height(88.dp)) }
            }
        }
    }
}

@Composable
private fun GroupHeader(name: String, count: Int) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text("$count", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskItem(
    task: Task,
    showSourceName: Boolean,
    onToggle: (Boolean) -> Unit,
    onUpdateDueDate: (String?) -> Unit
) {
    var showDatePicker by remember { mutableStateOf(false) }

    // Determine due date color
    val dueDateColor: Color = task.dueDate?.let { dateStr ->
        runCatching {
            val due = LocalDate.parse(dateStr.take(10))
            val today = LocalDate.now()
            when {
                due.isBefore(today) -> Color(0xFFD32F2F)   // red – overdue
                due.isEqual(today)  -> Color(0xFF388E3C)   // green – today
                else                -> Color(0xFF1565C0)   // blue – future
            }
        }.getOrElse { MaterialTheme.colorScheme.onSurfaceVariant }
    } ?: MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!task.isChecked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Circle checkbox
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    color = if (task.isChecked) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.outline,
                    shape = CircleShape
                )
                .background(
                    if (task.isChecked) MaterialTheme.colorScheme.onBackground
                    else MaterialTheme.colorScheme.background
                )
                .clickable { onToggle(!task.isChecked) },
            contentAlignment = Alignment.Center
        ) {
            if (task.isChecked) {
                Icon(Icons.Default.Check, contentDescription = null,
                    tint = MaterialTheme.colorScheme.background, modifier = Modifier.size(14.dp))
            }
        }

        Spacer(Modifier.width(14.dp))

        // Title + metadata
        Column(modifier = Modifier.weight(1f)) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (task.isChecked) TextDecoration.LineThrough else null
                ),
                color = if (task.isChecked) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (showSourceName || task.dueDate != null) {
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (showSourceName) {
                        // Small type badge
                        val badgeLabel = if (task.sourceType == SourceType.DATABASE) "DB" else "✓"
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.padding(end = 2.dp)
                        ) {
                            Text(
                                badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            task.sourceName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Due date chip on the right (clickable to edit if database task)
        if (task.dueDate != null || task.dueDatePropertyName != null) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (task.dueDate != null) dueDateColor.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable(enabled = task.sourceType == SourceType.DATABASE) {
                    showDatePicker = true
                }
            ) {
                Text(
                    text = task.dueDate?.take(10) ?: "Set date",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (task.dueDate != null) dueDateColor
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }

    // Date picker dialog
    if (showDatePicker && task.sourceType == SourceType.DATABASE) {
        DueDatePickerDialog(
            currentDate = task.dueDate?.take(10),
            onDismiss = { showDatePicker = false },
            onConfirm = { date ->
                showDatePicker = false
                onUpdateDueDate(date)
            },
            onClear = {
                showDatePicker = false
                onUpdateDueDate(null)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DueDatePickerDialog(
    currentDate: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onClear: () -> Unit
) {
    val initialMillis = remember(currentDate) {
        currentDate?.let { dateStr ->
            runCatching {
                val d = LocalDate.parse(dateStr)
                d.toEpochDay() * 86400000L + 12 * 3600000L // noon UTC to avoid timezone issues
            }.getOrNull()
        }
    }

    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialMillis ?: System.currentTimeMillis()
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Row {
                TextButton(onClick = onClear) { Text("Clear") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val d = java.time.Instant.ofEpochMilli(millis)
                            .atZone(java.time.ZoneOffset.UTC)
                            .toLocalDate()
                        onConfirm(d.toString())
                    }
                }) { Text("OK") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state = datePickerState)
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Icon(Icons.Outlined.CheckCircle, contentDescription = null,
            modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(16.dp))
        Text("No tasks yet", style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text("Tap + to add a task or add a Notion source from the menu.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

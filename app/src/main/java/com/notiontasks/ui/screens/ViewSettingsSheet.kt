package com.notiontasks.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notiontasks.data.model.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewSettingsSheet(
    current: TaskViewSettings,
    sources: List<NotionSource>,
    onDismiss: () -> Unit,
    onSave: (TaskViewSettings) -> Unit
) {
    var showCompleted by remember { mutableStateOf(current.showCompleted) }
    var showOverdue by remember { mutableStateOf(current.showOverdue) }
    var filterSourceType by remember { mutableStateOf(current.filterSourceType) }
    var sortField by remember { mutableStateOf(current.sortField) }
    var sortOrder by remember { mutableStateOf(current.sortOrder) }
    var groupBy by remember { mutableStateOf(current.groupBy) }
    var showSourceName by remember { mutableStateOf(current.showSourceName) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Text("View", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = {
                    onSave(current.copy(
                        showCompleted = showCompleted,
                        showOverdue = showOverdue,
                        filterSourceType = filterSourceType,
                        sortField = sortField,
                        sortOrder = sortOrder,
                        groupBy = groupBy,
                        showSourceName = showSourceName
                    ))
                    onDismiss()
                }) {
                    Text("Done", style = MaterialTheme.typography.titleMedium.copy(
                        color = MaterialTheme.colorScheme.primary))
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("Shown in list")

            ToggleRow(Icons.Outlined.AccessTime, "Overdue tasks", showOverdue, onChecked = { showOverdue = it })
            ToggleRow(Icons.Outlined.Cancel, "Cancelled tasks", false, {}, enabled = false)
            ToggleRow(Icons.Outlined.CheckCircle, "Completed tasks", showCompleted, onChecked = { showCompleted = it })
            ToggleRow(Icons.Outlined.Label, "Source name under task", showSourceName, onChecked = { showSourceName = it })

            Spacer(Modifier.height(16.dp))
            SectionLabel("Filter by type")

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.FilterAlt, null, modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text("Task type", style = MaterialTheme.typography.bodyLarge)
                }
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedButton(onClick = {}, modifier = Modifier.menuAnchor()) {
                        Text(filterSourceType.label)
                        Icon(Icons.Outlined.UnfoldMore, null, modifier = Modifier.size(16.dp))
                    }
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        FilterSourceType.entries.forEach { fst ->
                            DropdownMenuItem(
                                text = { Text(fst.label) },
                                onClick = { filterSourceType = fst; expanded = false }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("Sort")

            DropdownRow(
                icon = Icons.Outlined.Sort,
                label = "Sort",
                selectedLabel = sortField.label,
                options = SortField.entries.map { it.label },
                onSelect = { idx -> sortField = SortField.entries[idx] }
            )

            DropdownRow(
                icon = Icons.Outlined.ArrowDownward,
                label = "Order",
                selectedLabel = sortOrder.label,
                options = SortOrder.entries.map { it.label },
                onSelect = { idx -> sortOrder = SortOrder.entries[idx] }
            )

            Spacer(Modifier.height(16.dp))
            SectionLabel("Group")

            DropdownRow(
                icon = Icons.Outlined.TableRows,
                label = "Group",
                selectedLabel = groupBy.label,
                options = GroupBy.entries.map { it.label },
                onSelect = { idx -> groupBy = GroupBy.entries[idx] }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selectedLabel: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
        var expanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedButton(onClick = {}, modifier = Modifier.menuAnchor()) {
                Text(selectedLabel)
                Icon(Icons.Outlined.UnfoldMore, null, modifier = Modifier.size(16.dp))
            }
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEachIndexed { idx, option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = { onSelect(idx); expanded = false }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
internal fun ToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.background,
                checkedTrackColor = MaterialTheme.colorScheme.onBackground
            )
        )
    }
}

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

/**
 * Bottom sheet that lets the user pick a property from a connected database
 * and then choose which of its values to filter by.
 *
 * It works off the tasks already in memory (using unique values found in tasks)
 * so no extra API call is needed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertyFilterSheet(
    sources: List<NotionSource>,
    tasks: List<Task>,
    currentSettings: TaskViewSettings,
    onDismiss: () -> Unit,
    onSave: (TaskViewSettings) -> Unit
) {
    // Work with a mutable copy of property filters
    var propertyFilters by remember { mutableStateOf(currentSettings.propertyFilters.toMutableMap()) }

    // Only database sources
    val dbSources = sources.filter { it.type == SourceType.DATABASE }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Text("Filter by Property", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = {
                    onSave(currentSettings.copy(propertyFilters = propertyFilters))
                    onDismiss()
                }) {
                    Text("Done", style = MaterialTheme.typography.titleMedium.copy(
                        color = MaterialTheme.colorScheme.primary))
                }
            }

            Spacer(Modifier.height(8.dp))

            if (dbSources.isEmpty()) {
                Text("No database sources connected. Connect a Notion database to filter by its properties.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dbSources.forEach { source ->
                    // Find tasks from this source and collect unique property-value pairs
                    val sourceTasks = tasks.filter { it.sourceId == source.id && it.sourceType == SourceType.DATABASE }

                    // We can derive property names from task metadata
                    // (propertyName is the checkbox prop; for text properties we'd need schema)
                    // For now, show the checkbox/status property filter using isChecked conceptually
                    // A richer implementation uses getDatabaseSchema – wired from ViewModel

                    SectionLabel(source.name)

                    val currentFilter = propertyFilters[source.id]

                    // For demonstration, show "Status" filter (checked/unchecked) which is always available
                    Text("Completion status", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Pending", "Completed").forEach { option ->
                            val isSelected = currentFilter?.second?.contains(option) == true
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val existing = propertyFilters[source.id]
                                    val existingValues = existing?.second?.toMutableSet() ?: mutableSetOf()
                                    if (isSelected) existingValues.remove(option) else existingValues.add(option)
                                    if (existingValues.isEmpty()) {
                                        propertyFilters = propertyFilters.toMutableMap().also { it.remove(source.id) }
                                    } else {
                                        propertyFilters = propertyFilters.toMutableMap().also {
                                            it[source.id] = Pair("__status__", existingValues)
                                        }
                                    }
                                },
                                label = { Text(option) }
                            )
                        }
                    }

                    if (currentFilter != null) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = {
                            propertyFilters = propertyFilters.toMutableMap().also { it.remove(source.id) }
                        }) { Text("Clear filter") }
                    }

                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

package com.notiontasks.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notiontasks.data.model.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTaskSheet(
    sources: List<NotionSource>,
    addTaskSettings: AddTaskSettings,
    onDismiss: () -> Unit,
    onGetDatabaseSchema: (String, (List<DatabasePropertySchema>) -> Unit) -> Unit,
    onAddToPage: (String, String) -> Unit,
    onAddToDatabase: (String, String, Map<String, Any>) -> Unit,
    onSaveAddTaskSettings: (AddTaskSettings) -> Unit
) {
    // Which step we're on
    var step by remember { mutableStateOf(
        if (addTaskSettings.defaultSourceId != null) Step.FILL_TASK else Step.CHOOSE_SOURCE
    )}
    var selectedSource by remember { mutableStateOf(
        sources.find { it.id == addTaskSettings.defaultSourceId }
    )}
    var dbSchema by remember { mutableStateOf<List<DatabasePropertySchema>>(emptyList()) }
    var isLoadingSchema by remember { mutableStateOf(false) }
    var showPropertySettings by remember { mutableStateOf(false) }

    // Task field states
    var title by remember { mutableStateOf("") }
    // Map of propertyName -> user-typed value (for database properties)
    var propValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    // When a database source is selected, load its schema
    LaunchedEffect(selectedSource) {
        val src = selectedSource ?: return@LaunchedEffect
        if (src.type == SourceType.DATABASE) {
            isLoadingSchema = true
            onGetDatabaseSchema(src.id) { schema ->
                dbSchema = schema
                // Pre-fill default values
                val defaults = addTaskSettings.defaultPropertyValues[src.id] ?: emptyMap()
                propValues = defaults.toMutableMap()
                isLoadingSchema = false
            }
        }
    }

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
                TextButton(onClick = {
                    if (step == Step.FILL_TASK && addTaskSettings.defaultSourceId == null) {
                        step = Step.CHOOSE_SOURCE
                    } else {
                        onDismiss()
                    }
                }) { Text(if (step == Step.FILL_TASK && addTaskSettings.defaultSourceId == null) "Back" else "Cancel") }

                Text(
                    when (step) {
                        Step.CHOOSE_SOURCE -> "Add Task"
                        Step.FILL_TASK -> selectedSource?.name ?: "New Task"
                    },
                    style = MaterialTheme.typography.titleMedium
                )

                if (step == Step.FILL_TASK) {
                    TextButton(
                        onClick = {
                            val src = selectedSource ?: return@TextButton
                            if (title.isBlank()) return@TextButton
                            when (src.type) {
                                SourceType.PAGE -> onAddToPage(src.id, title)
                                SourceType.DATABASE -> {
                                    val builtProps = buildDatabaseProps(dbSchema, propValues,
                                        addTaskSettings.hiddenProperties[src.id] ?: emptySet())
                                    onAddToDatabase(src.id, title, builtProps)
                                }
                            }
                        },
                        enabled = title.isNotBlank()
                    ) {
                        Text("Save", style = MaterialTheme.typography.titleMedium.copy(
                            color = if (title.isNotBlank()) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                } else {
                    Spacer(Modifier.width(64.dp))
                }
            }

            Spacer(Modifier.height(16.dp))

            when (step) {
                Step.CHOOSE_SOURCE -> {
                    // Default source setting
                    if (sources.isNotEmpty()) {
                        Text("Choose where to add the task",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))

                        sources.forEach { source ->
                            ListItem(
                                modifier = Modifier
                                    .clickable {
                                        selectedSource = source
                                        title = ""
                                        propValues = emptyMap()
                                        step = Step.FILL_TASK
                                    }
                                    .padding(vertical = 2.dp),
                                headlineContent = { Text(source.name, fontWeight = FontWeight.Medium) },
                                supportingContent = {
                                    Text(if (source.type == SourceType.DATABASE) "Database" else "Page",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                },
                                leadingContent = {
                                    Surface(
                                        modifier = Modifier.size(36.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(source.icon ?: if (source.type == SourceType.DATABASE) "🗄" else "📄")
                                        }
                                    }
                                },
                                trailingContent = {
                                    // Pin as default button
                                    val isDefault = addTaskSettings.defaultSourceId == source.id
                                    IconButton(onClick = {
                                        onSaveAddTaskSettings(addTaskSettings.copy(
                                            defaultSourceId = if (isDefault) null else source.id
                                        ))
                                    }) {
                                        Icon(
                                            if (isDefault) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                            contentDescription = "Set as default",
                                            tint = if (isDefault) MaterialTheme.colorScheme.primary
                                                   else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        }
                    } else {
                        Text("No sources connected. Add a Notion page or database from the menu first.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Step.FILL_TASK -> {
                    val src = selectedSource ?: return@Column

                    // Title field
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Task title") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    // Database-specific property fields
                    if (src.type == SourceType.DATABASE) {
                        if (isLoadingSchema) {
                            Spacer(Modifier.height(16.dp))
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                        } else {
                            val hidden = addTaskSettings.hiddenProperties[src.id] ?: emptySet()
                            val visibleProps = dbSchema.filter { prop ->
                                prop.type != "title" && prop.type != "checkbox" &&
                                        !hidden.contains(prop.name) &&
                                        prop.type in listOf("rich_text", "number", "select",
                                            "multi_select", "date", "url", "email", "phone_number")
                            }

                            if (visibleProps.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                SectionLabel("Properties")
                                visibleProps.forEach { prop ->
                                    PropertyField(
                                        schema = prop,
                                        value = propValues[prop.name] ?: "",
                                        onValueChange = { v ->
                                            propValues = propValues.toMutableMap().also { it[prop.name] = v }
                                        }
                                    )
                                    Spacer(Modifier.height(8.dp))
                                }
                            }

                            Spacer(Modifier.height(16.dp))

                            // Property visibility settings toggle
                            TextButton(
                                onClick = { showPropertySettings = !showPropertySettings },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    if (showPropertySettings) Icons.Outlined.VisibilityOff else Icons.Outlined.Settings,
                                    null, modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (showPropertySettings) "Hide property settings" else "Property settings")
                            }

                            if (showPropertySettings) {
                                PropertyVisibilitySettings(
                                    schema = dbSchema,
                                    hiddenProperties = addTaskSettings.hiddenProperties[src.id] ?: emptySet(),
                                    onToggle = { propName, isHidden ->
                                        val currentHidden = addTaskSettings.hiddenProperties[src.id] ?: emptySet()
                                        val newHidden = if (isHidden) currentHidden + propName else currentHidden - propName
                                        onSaveAddTaskSettings(addTaskSettings.copy(
                                            hiddenProperties = addTaskSettings.hiddenProperties + (src.id to newHidden)
                                        ))
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class Step { CHOOSE_SOURCE, FILL_TASK }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PropertyField(
    schema: DatabasePropertySchema,
    value: String,
    onValueChange: (String) -> Unit
) {
    when (schema.type) {
        "select" -> {
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                OutlinedTextField(
                    value = value,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(schema.name) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                    shape = RoundedCornerShape(12.dp)
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("None") }, onClick = { onValueChange(""); expanded = false })
                    schema.selectOptions.forEach { opt ->
                        DropdownMenuItem(
                            text = { Text(opt.name) },
                            onClick = { onValueChange(opt.name); expanded = false }
                        )
                    }
                }
            }
        }
        "date" -> {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text("${schema.name} (YYYY-MM-DD)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                placeholder = { Text("e.g. 2025-12-31") }
            )
        }
        else -> {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(schema.name) },
                singleLine = schema.type != "rich_text",
                maxLines = if (schema.type == "rich_text") 3 else 1,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
        }
    }
}

@Composable
private fun PropertyVisibilitySettings(
    schema: List<DatabasePropertySchema>,
    hiddenProperties: Set<String>,
    onToggle: (String, Boolean) -> Unit
) {
    val editableTypes = listOf("rich_text", "number", "select", "multi_select",
        "date", "url", "email", "phone_number")
    val editableProps = schema.filter { it.type in editableTypes && it.type != "title" }

    if (editableProps.isEmpty()) {
        Text("No configurable properties found.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }

    SectionLabel("Show / hide fields when adding a task")
    editableProps.forEach { prop ->
        val isHidden = hiddenProperties.contains(prop.name)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(prop.name, style = MaterialTheme.typography.bodyMedium)
                Text(prop.type, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = !isHidden,
                onCheckedChange = { shown -> onToggle(prop.name, !shown) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.background,
                    checkedTrackColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    }
}

/**
 * Convert user-entered string values into Notion API property maps.
 */
private fun buildDatabaseProps(
    schema: List<DatabasePropertySchema>,
    values: Map<String, String>,
    hiddenProps: Set<String>
): Map<String, Any> {
    val result = mutableMapOf<String, Any>()
    schema.forEach { prop ->
        if (prop.type == "title" || hiddenProps.contains(prop.name)) return@forEach
        val rawValue = values[prop.name] ?: return@forEach
        if (rawValue.isBlank()) return@forEach

        val notionValue: Any = when (prop.type) {
            "rich_text" -> mapOf("rich_text" to listOf(
                mapOf("type" to "text", "text" to mapOf("content" to rawValue))
            ))
            "number" -> {
                val n = rawValue.toDoubleOrNull() ?: return@forEach
                mapOf("number" to n)
            }
            "select" -> mapOf("select" to mapOf("name" to rawValue))
            "multi_select" -> mapOf("multi_select" to rawValue.split(",").map { mapOf("name" to it.trim()) })
            "date" -> mapOf("date" to mapOf("start" to rawValue))
            "url" -> mapOf("url" to rawValue)
            "email" -> mapOf("email" to rawValue)
            "phone_number" -> mapOf("phone_number" to rawValue)
            "checkbox" -> mapOf("checkbox" to (rawValue.lowercase() == "true"))
            else -> return@forEach
        }
        result[prop.name] = notionValue
    }
    return result
}

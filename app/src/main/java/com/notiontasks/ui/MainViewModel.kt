package com.notiontasks.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notiontasks.data.model.*
import com.notiontasks.data.repository.NotionRepository
import com.notiontasks.data.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MainUiState(
    val isAuthenticated: Boolean = false,
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
    val tasks: List<Task> = emptyList(),
    val groupedTasks: Map<String, List<Task>> = emptyMap(),
    val sources: List<NotionSource> = emptyList(),
    val viewSettings: TaskViewSettings = TaskViewSettings(),
    val addTaskSettings: AddTaskSettings = AddTaskSettings(),
    val error: String? = null,
    val lastSyncedAt: String? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: NotionRepository,
    private val prefs: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.isAuthenticated.collect { auth ->
                _uiState.update { it.copy(isAuthenticated = auth) }
                if (auth) loadData()
            }
        }
    }

    private fun loadData() {
        viewModelScope.launch {
            combine(
                repository.getAllTasks(),
                repository.viewSettings,
                repository.getAllSources(),
                repository.addTaskSettings
            ) { tasks, settings, sources, addSettings ->
                Triple(Triple(tasks, settings, sources), addSettings, Unit)
            }.collect { (inner, addSettings, _) ->
                val (tasks, settings, sources) = inner
                val filtered = applySettings(tasks, settings)
                val grouped = groupTasks(filtered, settings)
                _uiState.update { state ->
                    state.copy(
                        tasks = filtered,
                        groupedTasks = grouped,
                        viewSettings = settings,
                        sources = sources,
                        addTaskSettings = addSettings
                    )
                }
            }
        }
    }

    fun sync() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, error = null) }
            repository.syncAll()
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(isSyncing = false, lastSyncedAt = java.time.LocalTime.now().toString())
                    }
                }
                .onFailure { e ->
                    _uiState.update { state ->
                        state.copy(isSyncing = false, error = e.message ?: "Sync failed")
                    }
                }
        }
    }

    fun toggleTask(task: Task, checked: Boolean) {
        viewModelScope.launch {
            repository.toggleTask(task, checked)
                .onFailure { e ->
                    _uiState.update { it.copy(error = "Failed to update task: ${e.message}") }
                }
        }
    }

    fun updateDueDate(task: Task, newDate: String?) {
        viewModelScope.launch {
            repository.updateDueDate(task, newDate)
                .onFailure { e ->
                    _uiState.update { it.copy(error = "Failed to update due date: ${e.message}") }
                }
        }
    }

    fun addTaskToPage(pageId: String, title: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            repository.addTaskToPage(pageId, title)
                .onSuccess { _uiState.update { it.copy(isLoading = false) } }
                .onFailure { e -> _uiState.update { it.copy(isLoading = false, error = "Failed to add task: ${e.message}") } }
        }
    }

    fun addTaskToDatabase(databaseId: String, title: String, extraProperties: Map<String, Any> = emptyMap()) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            repository.addTaskToDatabase(databaseId, title, extraProperties)
                .onSuccess { _uiState.update { it.copy(isLoading = false) } }
                .onFailure { e -> _uiState.update { it.copy(isLoading = false, error = "Failed to add task: ${e.message}") } }
        }
    }

    fun getDatabaseSchema(databaseId: String, onResult: (List<DatabasePropertySchema>) -> Unit) {
        viewModelScope.launch {
            repository.getDatabaseSchema(databaseId)
                .onSuccess { schema -> onResult(schema) }
                .onFailure { e -> _uiState.update { it.copy(error = "Failed to load database schema: ${e.message}") } }
        }
    }

    fun updateViewSettings(settings: TaskViewSettings) {
        viewModelScope.launch { repository.saveViewSettings(settings) }
    }

    fun updateAddTaskSettings(settings: AddTaskSettings) {
        viewModelScope.launch { repository.saveAddTaskSettings(settings) }
    }

    fun removeSource(id: String) {
        viewModelScope.launch { repository.removeSource(id) }
    }

    fun toggleSource(id: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleSource(id, enabled)
            sync()
        }
    }

    fun clearError() = _uiState.update { it.copy(error = null) }

    fun handleOAuthCallback(code: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            repository.exchangeCodeForToken(code)
                .onSuccess { tokenResponse ->
                    prefs.saveAuthToken(
                        token = tokenResponse.accessToken,
                        workspaceName = tokenResponse.workspaceName,
                        workspaceId = tokenResponse.workspaceId,
                        userName = tokenResponse.owner?.user?.name
                    )
                    _uiState.update { it.copy(isLoading = false, isAuthenticated = true) }
                    sync()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoading = false, error = e.message) }
                }
        }
    }

    /** Save a manually-entered internal integration token and start syncing. */
    fun connectWithToken(token: String) {
        viewModelScope.launch {
            prefs.saveAuthToken(
                token = token,
                workspaceName = null,
                workspaceId = null,
                userName = null
            )
            _uiState.update { it.copy(isAuthenticated = true) }
            sync()
        }
    }

    fun signOut() {
        viewModelScope.launch {
            prefs.clearAuth()
            _uiState.update { MainUiState() }
        }
    }

    // ─── Filter / Sort / Group ────────────────────────────────────────────

    private fun applySettings(tasks: List<Task>, settings: TaskViewSettings): List<Task> {
        var result = tasks

        // Filter by completion
        if (!settings.showCompleted) result = result.filter { !it.isChecked }

        // Filter overdue (tasks with due date in the past that are not completed)
        if (!settings.showOverdue) {
            val today = java.time.LocalDate.now().toString()
            result = result.filter { task ->
                task.dueDate == null || task.dueDate >= today || task.isChecked
            }
        }

        // Filter by source type
        result = when (settings.filterSourceType) {
            FilterSourceType.ALL -> result
            FilterSourceType.DATABASE -> result.filter { it.sourceType == SourceType.DATABASE }
            FilterSourceType.CHECKLIST -> result.filter { it.sourceType == SourceType.PAGE }
        }

        // Filter by selected source IDs
        if (settings.filterSourceIds.isNotEmpty()) {
            result = result.filter { it.sourceId in settings.filterSourceIds }
        }

        // Property value filters
        if (settings.propertyFilters.isNotEmpty()) {
            // NOTE: Property filters are applied at UI layer with known values from tasks
            // Each task's sourceId -> check if that database has a filter configured
            // This is a simplified check comparing stored string values in tasks
            // A full implementation would require additional data in TaskEntity
        }

        // Sort
        result = when (settings.sortField) {
            SortField.TITLE -> result.sortedBy { it.title.lowercase() }
            SortField.CREATED_TIME -> result.sortedBy { it.createdTime }
            SortField.LAST_EDITED_TIME -> result.sortedBy { it.lastEditedTime }
            SortField.DUE_DATE -> result.sortedWith(compareBy(nullsLast()) { it.dueDate })
            SortField.SOURCE -> result.sortedBy { it.sourceName.lowercase() }
            SortField.TYPE -> result.sortedBy { it.sourceType.name }
        }

        if (settings.sortOrder == SortOrder.DESCENDING) result = result.reversed()

        return result
    }

    private fun groupTasks(tasks: List<Task>, settings: TaskViewSettings): Map<String, List<Task>> {
        return when (settings.groupBy) {
            GroupBy.NONE -> mapOf("All Tasks" to tasks)
            GroupBy.SOURCE -> tasks.groupBy { it.sourceName }
            GroupBy.STATUS -> {
                val map = tasks.groupBy { if (it.isChecked) "Completed" else "Pending" }
                linkedMapOf<String, List<Task>>().apply {
                    map["Pending"]?.let { put("Pending", it) }
                    map["Completed"]?.let { put("Completed", it) }
                }
            }
            GroupBy.DUE_DATE -> tasks.groupBy { task ->
                task.dueDate?.let { "Due $it" } ?: "No Due Date"
            }
            GroupBy.TYPE -> tasks.groupBy { task ->
                if (task.sourceType == SourceType.DATABASE) "Database Items" else "Checklist Items"
            }
        }
    }
}

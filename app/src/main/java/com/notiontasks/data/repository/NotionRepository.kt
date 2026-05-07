package com.notiontasks.data.repository

import android.util.Base64
import com.notiontasks.BuildConfig
import com.notiontasks.data.api.*
import com.notiontasks.data.model.*
import kotlinx.coroutines.flow.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotionRepository @Inject constructor(
    private val api: NotionApiService,
    private val sourceDao: SourceDao,
    private val taskDao: TaskDao,
    private val prefs: PreferencesRepository
) {

    // ─── Auth ──────────────────────────────────────────────────────────────

    suspend fun exchangeCodeForToken(code: String): Result<NotionTokenResponse> = runCatching {
        val credentials = "${BuildConfig.NOTION_CLIENT_ID}:${BuildConfig.NOTION_CLIENT_SECRET}"
        val basicAuth = "Basic " + Base64.encodeToString(credentials.toByteArray(), Base64.NO_WRAP)
        val body = "grant_type=authorization_code&code=$code&redirect_uri=${BuildConfig.NOTION_REDIRECT_URI}"
            .toRequestBody("application/x-www-form-urlencoded".toMediaType())
        api.exchangeToken(BuildConfig.NOTION_OAUTH_URL, basicAuth, body)
    }

    // ─── Sources ───────────────────────────────────────────────────────────

    fun getAllSources(): Flow<List<NotionSource>> =
        sourceDao.getAllSources().map { list -> list.map { it.toDomain() } }

    suspend fun addSource(source: NotionSource) {
        sourceDao.insertSource(source.toEntity())
    }

    suspend fun removeSource(id: String) {
        sourceDao.deleteById(id)
        taskDao.deleteBySource(id)
    }

    suspend fun toggleSource(id: String, enabled: Boolean) {
        sourceDao.setEnabled(id, enabled)
    }

    suspend fun searchAvailableSources(query: String = ""): Result<List<NotionSource>> = runCatching {
        val results = mutableListOf<NotionSource>()

        val pageReq = NotionSearchRequest(filter = NotionSearchFilter("page"), sort = NotionSearchSort())
        val pages = api.search(pageReq)
        results += pages.results
            .filter { !it.archived }
            .filter { query.isEmpty() || it.getTitle().contains(query, ignoreCase = true) }
            .map { page ->
                NotionSource(id = page.id, name = page.getTitle(), type = SourceType.PAGE, icon = page.icon?.emoji)
            }

        val dbReq = NotionSearchRequest(filter = NotionSearchFilter("database"), sort = NotionSearchSort())
        val databases = api.search(dbReq)
        results += databases.results
            .filter { !it.archived }
            .filter { query.isEmpty() || it.getTitle().contains(query, ignoreCase = true) }
            .map { db ->
                NotionSource(id = db.id, name = db.getTitle(), type = SourceType.DATABASE, icon = db.icon?.emoji)
            }

        results
    }

    // ─── Database schema (for add-task property forms) ────────────────────

    suspend fun getDatabaseSchema(databaseId: String): Result<List<DatabasePropertySchema>> = runCatching {
        val db = api.getDatabase(databaseId)
        parseDatabaseSchema(db.properties ?: emptyMap())
    }

    private fun parseDatabaseSchema(properties: Map<String, Any?>): List<DatabasePropertySchema> {
        return properties.mapNotNull { (name, value) ->
            val m = value as? Map<*, *> ?: return@mapNotNull null
            val type = m["type"]?.toString() ?: return@mapNotNull null

            val selectOptions = when (type) {
                "select" -> {
                    val opts = (m["select"] as? Map<*, *>)?.get("options") as? List<*>
                    opts?.mapNotNull { opt ->
                        val o = opt as? Map<*, *> ?: return@mapNotNull null
                        SelectOption(
                            id = o["id"]?.toString() ?: "",
                            name = o["name"]?.toString() ?: "",
                            color = o["color"]?.toString() ?: ""
                        )
                    } ?: emptyList()
                }
                else -> emptyList()
            }

            val multiSelectOptions = when (type) {
                "multi_select" -> {
                    val opts = (m["multi_select"] as? Map<*, *>)?.get("options") as? List<*>
                    opts?.mapNotNull { opt ->
                        val o = opt as? Map<*, *> ?: return@mapNotNull null
                        SelectOption(
                            id = o["id"]?.toString() ?: "",
                            name = o["name"]?.toString() ?: "",
                            color = o["color"]?.toString() ?: ""
                        )
                    } ?: emptyList()
                }
                else -> emptyList()
            }

            DatabasePropertySchema(
                name = name,
                type = type,
                selectOptions = selectOptions,
                multiSelectOptions = multiSelectOptions
            )
        }
    }

    // ─── Tasks ─────────────────────────────────────────────────────────────

    fun getAllTasks(): Flow<List<Task>> =
        taskDao.getAllTasks().map { list -> list.map { it.toDomain() } }

    suspend fun syncAll(): Result<Int> = runCatching {
        val sources = sourceDao.getEnabledSources().first()
        var count = 0
        for (source in sources) {
            val tasks = when (source.type) {
                "PAGE" -> fetchTasksFromPage(source.id, source.name)
                "DATABASE" -> fetchTasksFromDatabase(source.id, source.name)
                else -> emptyList()
            }
            taskDao.deleteBySource(source.id)
            taskDao.insertTasks(tasks.map { it.toEntity() })
            count += tasks.size
        }
        count
    }

    private suspend fun fetchTasksFromPage(
        pageId: String,
        pageName: String,
        parentId: String = pageId
    ): List<Task> {
        val tasks = mutableListOf<Task>()
        var cursor: String? = null
        do {
            val response = api.getBlockChildren(parentId, startCursor = cursor)
            for (block in response.results) {
                if (block.type == "to_do" && block.toDo != null && !block.archived) {
                    tasks += Task(
                        id = "${pageId}_${block.id}",
                        title = block.toDo.plainText(),
                        isChecked = block.toDo.checked,
                        sourceId = pageId,
                        sourceName = pageName,
                        sourceType = SourceType.PAGE,
                        blockId = block.id,
                        propertyName = null,
                        createdTime = block.createdTime,
                        lastEditedTime = block.lastEditedTime
                    )
                }
                if (block.hasChildren && block.type != "child_page") {
                    tasks += fetchTasksFromPage(pageId, pageName, block.id)
                }
            }
            cursor = if (response.hasMore) response.nextCursor else null
        } while (cursor != null)
        return tasks
    }

    private suspend fun fetchTasksFromDatabase(databaseId: String, dbName: String): List<Task> {
        val tasks = mutableListOf<Task>()
        var cursor: String? = null
        do {
            val request = NotionDatabaseQueryRequest(startCursor = cursor)
            val response = api.queryDatabase(databaseId, request)
            for (page in response.results) {
                if (page.archived) continue
                val props = page.properties ?: continue
                val titleText = page.getTitle()

                val checkboxProp = props.entries.firstOrNull { entry ->
                    (entry.value as? Map<*, *>)?.get("type") == "checkbox"
                }
                val isChecked = checkboxProp?.let { entry ->
                    (entry.value as? Map<*, *>)?.get("checkbox") as? Boolean
                } ?: false

                // Find due date property (any date property with "due" in name, or first date prop)
                val dueDateEntry = props.entries.firstOrNull { entry ->
                    (entry.value as? Map<*, *>)?.get("type") == "date" &&
                            entry.key.lowercase().contains("due")
                } ?: props.entries.firstOrNull { entry ->
                    (entry.value as? Map<*, *>)?.get("type") == "date"
                }
                val dueDate = dueDateEntry?.let { entry ->
                    ((entry.value as? Map<*, *>)?.get("date") as? Map<*, *>)?.get("start") as? String
                }

                tasks += Task(
                    id = "${databaseId}_${page.id}",
                    title = titleText,
                    isChecked = isChecked,
                    sourceId = databaseId,
                    sourceName = dbName,
                    sourceType = SourceType.DATABASE,
                    blockId = null,
                    propertyName = checkboxProp?.key,
                    createdTime = page.createdTime,
                    lastEditedTime = page.lastEditedTime,
                    dueDate = dueDate,
                    dueDatePropertyName = dueDateEntry?.key
                )
            }
            cursor = if (response.hasMore) response.nextCursor else null
        } while (cursor != null)
        return tasks
    }

    // ─── Toggle task ──────────────────────────────────────────────────────

    suspend fun toggleTask(task: Task, checked: Boolean): Result<Unit> = runCatching {
        taskDao.setChecked(task.id, checked)
        when (task.sourceType) {
            SourceType.PAGE -> {
                val blockId = task.blockId ?: throw IllegalStateException("No block ID for page task")
                api.updateBlock(blockId, NotionUpdateBlockRequest(NotionToDoUpdate(checked)))
            }
            SourceType.DATABASE -> {
                val pageId = task.id.removePrefix("${task.sourceId}_")
                val propName = task.propertyName ?: throw IllegalStateException("No property name")
                api.updatePage(pageId, NotionUpdatePageRequest(mapOf(propName to mapOf("checkbox" to checked))))
            }
        }
    }

    // ─── Update due date ──────────────────────────────────────────────────

    suspend fun updateDueDate(task: Task, newDate: String?): Result<Unit> = runCatching {
        if (task.sourceType != SourceType.DATABASE) throw IllegalStateException("Due date only for database tasks")
        val pageId = task.id.removePrefix("${task.sourceId}_")
        val propName = task.dueDatePropertyName ?: throw IllegalStateException("No due date property")
        val dateValue = if (newDate != null) mapOf("date" to mapOf("start" to newDate)) else mapOf("date" to null)
        api.updatePage(pageId, NotionUpdatePageRequest(mapOf(propName to dateValue)))
        taskDao.setDueDate(task.id, newDate)
    }

    // ─── Add task ─────────────────────────────────────────────────────────

    /**
     * Add a new checklist item to a page.
     */
    suspend fun addTaskToPage(pageId: String, title: String): Result<Task> = runCatching {
        val block = mapOf(
            "object" to "block",
            "type" to "to_do",
            "to_do" to mapOf(
                "rich_text" to listOf(
                    mapOf("type" to "text", "text" to mapOf("content" to title))
                ),
                "checked" to false
            )
        )
        val response = api.appendBlockChildren(pageId, NotionAppendBlockRequest(listOf(block)))
        val createdBlock = response.results.first()
        // Get page name from sources
        val sourceName = sourceDao.getAllSources().first().find { it.id == pageId }?.name ?: "Page"
        val now = java.time.Instant.now().toString()
        val task = Task(
            id = "${pageId}_${createdBlock.id}",
            title = title,
            isChecked = false,
            sourceId = pageId,
            sourceName = sourceName,
            sourceType = SourceType.PAGE,
            blockId = createdBlock.id,
            propertyName = null,
            createdTime = now,
            lastEditedTime = now
        )
        taskDao.insertTask(task.toEntity())
        task
    }

    /**
     * Add a new page (row) to a database.
     * [properties] is a map of propertyName -> Notion property value map
     */
    suspend fun addTaskToDatabase(
        databaseId: String,
        title: String,
        extraProperties: Map<String, Any> = emptyMap()
    ): Result<Task> = runCatching {
        val titleProp: Map<String, Any> = mapOf(
            "title" to listOf(
                mapOf("type" to "text", "text" to mapOf("content" to title))
            )
        )
        // Merge title with extra properties
        val allProps = mutableMapOf<String, Any>()
        allProps["Name"] = titleProp  // Notion default title property name
        allProps.putAll(extraProperties)

        val page = api.createPage(
            NotionCreatePageRequest(
                parent = mapOf("database_id" to databaseId),
                properties = allProps
            )
        )
        val sourceName = sourceDao.getAllSources().first().find { it.id == databaseId }?.name ?: "Database"
        val now = java.time.Instant.now().toString()
        val task = Task(
            id = "${databaseId}_${page.id}",
            title = page.getTitle().takeIf { it.isNotBlank() } ?: title,
            isChecked = false,
            sourceId = databaseId,
            sourceName = sourceName,
            sourceType = SourceType.DATABASE,
            blockId = null,
            propertyName = null,
            createdTime = now,
            lastEditedTime = now
        )
        taskDao.insertTask(task.toEntity())
        task
    }

    // ─── View & add-task settings ─────────────────────────────────────────

    val viewSettings: Flow<TaskViewSettings> = prefs.viewSettings
    suspend fun saveViewSettings(settings: TaskViewSettings) = prefs.saveViewSettings(settings)

    val addTaskSettings: Flow<AddTaskSettings> = prefs.addTaskSettings
    suspend fun saveAddTaskSettings(settings: AddTaskSettings) = prefs.saveAddTaskSettings(settings)
}

// ─── Mapping extensions ───────────────────────────────────────────────────────

private fun SourceEntity.toDomain() = NotionSource(
    id = id, name = name,
    type = SourceType.valueOf(type),
    icon = icon, isEnabled = isEnabled
)

private fun NotionSource.toEntity() = SourceEntity(
    id = id, name = name, type = type.name,
    icon = icon, isEnabled = isEnabled
)

private fun TaskEntity.toDomain() = Task(
    id = id, title = title, isChecked = isChecked,
    sourceId = sourceId, sourceName = sourceName,
    sourceType = SourceType.valueOf(sourceType),
    blockId = blockId, propertyName = propertyName,
    createdTime = createdTime, lastEditedTime = lastEditedTime,
    dueDate = dueDate, dueDatePropertyName = dueDatePropertyName
)

private fun Task.toEntity() = TaskEntity(
    id = id, title = title, isChecked = isChecked,
    sourceId = sourceId, sourceName = sourceName,
    sourceType = sourceType.name,
    blockId = blockId, propertyName = propertyName,
    createdTime = createdTime, lastEditedTime = lastEditedTime,
    dueDate = dueDate, dueDatePropertyName = dueDatePropertyName
)

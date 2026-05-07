package com.notiontasks.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.notiontasks.data.model.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "notion_tasks_prefs")

@Singleton
class PreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val WORKSPACE_NAME = stringPreferencesKey("workspace_name")
        val WORKSPACE_ID = stringPreferencesKey("workspace_id")
        val USER_NAME = stringPreferencesKey("user_name")
        // View settings
        val SHOW_COMPLETED = booleanPreferencesKey("show_completed")
        val SHOW_OVERDUE = booleanPreferencesKey("show_overdue")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val GROUP_BY = stringPreferencesKey("group_by")
        val FILTER_SOURCE_TYPE = stringPreferencesKey("filter_source_type")
        val SHOW_SOURCE_NAME = booleanPreferencesKey("show_source_name")
        val PROPERTY_FILTERS_JSON = stringPreferencesKey("property_filters_json")
        // Add-task settings
        val ADD_TASK_SETTINGS_JSON = stringPreferencesKey("add_task_settings_json")
    }

    // ─── Auth token ───────────────────────────────────────────────────────

    val accessToken: Flow<String?> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { it[Keys.ACCESS_TOKEN] }

    val isAuthenticated: Flow<Boolean> = accessToken.map { !it.isNullOrBlank() }

    val workspaceName: Flow<String?> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { it[Keys.WORKSPACE_NAME] }

    val userName: Flow<String?> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { it[Keys.USER_NAME] }

    suspend fun saveAuthToken(
        token: String,
        workspaceName: String?,
        workspaceId: String?,
        userName: String?
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = token
            workspaceName?.let { prefs[Keys.WORKSPACE_NAME] = it }
            workspaceId?.let { prefs[Keys.WORKSPACE_ID] = it }
            userName?.let { prefs[Keys.USER_NAME] = it }
        }
    }

    suspend fun clearAuth() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.WORKSPACE_NAME)
            prefs.remove(Keys.WORKSPACE_ID)
            prefs.remove(Keys.USER_NAME)
        }
    }

    // ─── View settings ────────────────────────────────────────────────────

    val viewSettings: Flow<TaskViewSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            val propFilters = prefs[Keys.PROPERTY_FILTERS_JSON]?.let { json ->
                try {
                    // stored as JSON: { "dbId": ["propName", ["val1","val2"]] }
                    val type = Types.newParameterizedType(
                        Map::class.java, String::class.java,
                        Types.newParameterizedType(List::class.java, Any::class.java)
                    )
                    val adapter = moshi.adapter<Map<String, List<Any>>>(type)
                    val raw = adapter.fromJson(json) ?: emptyMap()
                    raw.mapValues { (_, v) ->
                        val propName = v[0] as? String ?: ""
                        @Suppress("UNCHECKED_CAST")
                        val values = (v[1] as? List<String>) ?: emptyList()
                        Pair(propName, values.toSet())
                    }
                } catch (e: Exception) { emptyMap() }
            } ?: emptyMap()

            TaskViewSettings(
                showCompleted = prefs[Keys.SHOW_COMPLETED] ?: true,
                showOverdue = prefs[Keys.SHOW_OVERDUE] ?: true,
                sortField = prefs[Keys.SORT_FIELD]?.let { runCatching { SortField.valueOf(it) }.getOrNull() }
                    ?: SortField.CREATED_TIME,
                sortOrder = prefs[Keys.SORT_ORDER]?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() }
                    ?: SortOrder.DESCENDING,
                groupBy = prefs[Keys.GROUP_BY]?.let { runCatching { GroupBy.valueOf(it) }.getOrNull() }
                    ?: GroupBy.NONE,
                filterSourceType = prefs[Keys.FILTER_SOURCE_TYPE]?.let {
                    runCatching { FilterSourceType.valueOf(it) }.getOrNull()
                } ?: FilterSourceType.ALL,
                showSourceName = prefs[Keys.SHOW_SOURCE_NAME] ?: true,
                propertyFilters = propFilters
            )
        }

    suspend fun saveViewSettings(settings: TaskViewSettings) {
        val propFiltersJson = try {
            val type = Types.newParameterizedType(
                Map::class.java, String::class.java,
                Types.newParameterizedType(List::class.java, Any::class.java)
            )
            val adapter = moshi.adapter<Map<String, List<Any>>>(type)
            val raw = settings.propertyFilters.mapValues { (_, v) ->
                listOf(v.first, v.second.toList())
            }
            adapter.toJson(raw)
        } catch (e: Exception) { "{}" }

        context.dataStore.edit { prefs ->
            prefs[Keys.SHOW_COMPLETED] = settings.showCompleted
            prefs[Keys.SHOW_OVERDUE] = settings.showOverdue
            prefs[Keys.SORT_FIELD] = settings.sortField.name
            prefs[Keys.SORT_ORDER] = settings.sortOrder.name
            prefs[Keys.GROUP_BY] = settings.groupBy.name
            prefs[Keys.FILTER_SOURCE_TYPE] = settings.filterSourceType.name
            prefs[Keys.SHOW_SOURCE_NAME] = settings.showSourceName
            prefs[Keys.PROPERTY_FILTERS_JSON] = propFiltersJson
        }
    }

    // ─── Add-task settings ────────────────────────────────────────────────

    val addTaskSettings: Flow<AddTaskSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            prefs[Keys.ADD_TASK_SETTINGS_JSON]?.let { json ->
                try {
                    // Simple manual parse: defaultSourceId|hiddenProps_json|defaultVals_json
                    val parts = json.split("|||", limit = 3)
                    val defaultSourceId = parts.getOrNull(0)?.takeIf { it.isNotBlank() }
                    val hiddenType = Types.newParameterizedType(
                        Map::class.java, String::class.java,
                        Types.newParameterizedType(Set::class.java, String::class.java)
                    )
                    @Suppress("UNCHECKED_CAST")
                    val hiddenRaw = parts.getOrNull(1)?.let { h ->
                        val t = Types.newParameterizedType(Map::class.java, String::class.java,
                            Types.newParameterizedType(List::class.java, String::class.java))
                        (moshi.adapter<Map<String,List<String>>>(t).fromJson(h) ?: emptyMap())
                            .mapValues { it.value.toSet() }
                    } ?: emptyMap()
                    val defaultVals = parts.getOrNull(2)?.let { d ->
                        val t = Types.newParameterizedType(Map::class.java, String::class.java,
                            Types.newParameterizedType(Map::class.java, String::class.java, String::class.java))
                        moshi.adapter<Map<String,Map<String,String>>>(t).fromJson(d) ?: emptyMap()
                    } ?: emptyMap()
                    AddTaskSettings(defaultSourceId, hiddenRaw, defaultVals)
                } catch (e: Exception) { AddTaskSettings() }
            } ?: AddTaskSettings()
        }

    suspend fun saveAddTaskSettings(settings: AddTaskSettings) {
        val hiddenType = Types.newParameterizedType(Map::class.java, String::class.java,
            Types.newParameterizedType(List::class.java, String::class.java))
        val hiddenJson = moshi.adapter<Map<String,List<String>>>(hiddenType)
            .toJson(settings.hiddenProperties.mapValues { it.value.toList() })
        val defaultValsType = Types.newParameterizedType(Map::class.java, String::class.java,
            Types.newParameterizedType(Map::class.java, String::class.java, String::class.java))
        val defaultValsJson = moshi.adapter<Map<String,Map<String,String>>>(defaultValsType)
            .toJson(settings.defaultPropertyValues)
        val json = "${settings.defaultSourceId ?: ""}|||$hiddenJson|||$defaultValsJson"
        context.dataStore.edit { prefs ->
            prefs[Keys.ADD_TASK_SETTINGS_JSON] = json
        }
    }
}

// Extension: save a raw internal integration token (no OAuth exchange needed)

package com.spotify.expressive.data.history

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotify.expressive.domain.repository.SearchHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.searchHistoryDataStore by preferencesDataStore(name = "spotify_search_history")

class SearchHistoryRepository(
    context: Context,
    private val scope: CoroutineScope,
) : SearchHistory {
    private val dataStore = context.searchHistoryDataStore
    private val json = Json { ignoreUnknownKeys = true }

    override val history: StateFlow<List<String>> = dataStore.data
        .map { prefs ->
            val raw = prefs[KEY_HISTORY]
            if (raw.isNullOrBlank()) {
                emptyList()
            } else {
                runCatching {
                    json.decodeFromString<List<String>>(raw)
                }.getOrDefault(emptyList())
            }
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList(),
        )

    override suspend fun addQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return

        dataStore.edit { prefs ->
            val current = prefs[KEY_HISTORY]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
            } ?: emptyList()

            val updated = (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) })
                .take(25)

            prefs[KEY_HISTORY] = json.encodeToString(updated)
        }
    }

    override suspend fun removeQuery(query: String) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_HISTORY]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
            } ?: emptyList()

            val updated = current.filterNot { it.equals(query.trim(), ignoreCase = true) }
            prefs[KEY_HISTORY] = json.encodeToString(updated)
        }
    }

    override suspend fun clearHistory() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_HISTORY)
        }
    }

    private companion object {
        val KEY_HISTORY = stringPreferencesKey("search_history_items")
    }
}

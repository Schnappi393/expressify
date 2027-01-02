package com.spotify.expressive.domain.repository

import kotlinx.coroutines.flow.StateFlow

/** Zuletzt eingetippte Suchbegriffe, der neueste zuerst. */
interface SearchHistory {
    val history: StateFlow<List<String>>
    suspend fun addQuery(query: String)
    suspend fun removeQuery(query: String)
    suspend fun clearHistory()
}

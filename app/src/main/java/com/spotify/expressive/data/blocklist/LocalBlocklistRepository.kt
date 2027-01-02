package com.spotify.expressive.data.blocklist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.repository.BlocklistChange
import com.spotify.expressive.domain.repository.BlocklistRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.serialization.json.Json

/** Liegt unter einem eigenen Schlüssel bei den Einstellungen und kommt so mit in die Sicherung. */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalBlocklistRepository(
    private val store: DataStore<Preferences>,
    scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : BlocklistRepository {

    override val blocklist: StateFlow<Blocklist> = store.data
        .map { prefs -> prefs[KEY_BLOCKED_MUSIC] }
        .distinctUntilChanged()
        .transformLatest { raw ->
            val stored = decode(raw)
            while (true) {
                val now = nowMs()
                val active = stored.filter { it.isActiveAt(now) }
                emit(Blocklist(active))
                val nextEndMs = active.mapNotNull { it.untilMs }.minOrNull() ?: break
                // Im Tiefschlaf des Geräts steht diese Uhr, deshalb zwischendurch nachsehen
                delay((nextEndMs - now).coerceIn(MIN_WAIT_MS, MAX_WAIT_MS))
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, Blocklist.EMPTY)

    override suspend fun block(entry: BlockedEntry): Result<BlocklistChange> = update { entries ->
        BlocklistChange(added = listOf(entry), removed = entries.filter { it.key == entry.key })
    }

    override suspend fun unblock(entries: Collection<BlockedEntry>): Result<BlocklistChange> {
        val keys = entries.mapTo(HashSet()) { it.key }
        return update { stored -> BlocklistChange(removed = stored.filter { it.key in keys }) }
    }

    override suspend fun undo(change: BlocklistChange): Result<BlocklistChange> {
        val keys = (change.added + change.removed).mapTo(HashSet()) { it.key }
        return update { stored -> BlocklistChange(added = change.removed, removed = stored.filter { it.key in keys }) }
    }

    private suspend fun update(plan: (List<BlockedEntry>) -> BlocklistChange): Result<BlocklistChange> = try {
        var change = BlocklistChange()
        store.edit { prefs ->
            val now = nowMs()
            val active = decode(prefs[KEY_BLOCKED_MUSIC]).filter { it.isActiveAt(now) }
            change = plan(active)
            val updated = (change.added + (active - change.removed.toSet())).sortedByDescending { it.blockedAtMs }
            if (updated.isEmpty()) prefs.remove(KEY_BLOCKED_MUSIC) else prefs[KEY_BLOCKED_MUSIC] = json.encodeToString(updated)
        }
        Result.success(change)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private fun decode(raw: String?): List<BlockedEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<BlockedEntry>>(raw) }.getOrDefault(emptyList())
    }

    private companion object {
        val KEY_BLOCKED_MUSIC = stringPreferencesKey("blocked_music")
        val json = Json { ignoreUnknownKeys = true }
        const val MIN_WAIT_MS = 1_000L
        const val MAX_WAIT_MS = 3_600_000L
    }
}

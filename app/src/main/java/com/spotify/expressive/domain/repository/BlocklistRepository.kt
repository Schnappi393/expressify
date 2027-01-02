package com.spotify.expressive.domain.repository

import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.Blocklist
import kotlinx.coroutines.flow.StateFlow

/** Was eine Änderung hinzugefügt und entfernt hat; genug, um sie rückgängig zu machen. */
data class BlocklistChange(
    val added: List<BlockedEntry> = emptyList(),
    val removed: List<BlockedEntry> = emptyList(),
)

/** Songs und Künstler, die nicht mehr gespielt werden sollen. Liegt nur auf dem Gerät. */
interface BlocklistRepository {
    /** Abgelaufene Sperren verschwinden daraus von selbst. */
    val blocklist: StateFlow<Blocklist>

    /** Ersetzt eine vorhandene Sperre desselben Songs oder Künstlers. */
    suspend fun block(entry: BlockedEntry): Result<BlocklistChange>
    suspend fun unblock(entries: Collection<BlockedEntry>): Result<BlocklistChange>
    suspend fun undo(change: BlocklistChange): Result<BlocklistChange>
}

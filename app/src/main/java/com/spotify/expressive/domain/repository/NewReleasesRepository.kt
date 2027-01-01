package com.spotify.expressive.domain.repository

import com.spotify.expressive.domain.model.Album
import kotlinx.coroutines.flow.StateFlow

/** Neuerscheinungen der gefolgten Künstler: dauerhaft gespeichert und in kleinen Bündeln aufgefrischt. */
interface NewReleasesRepository {
    /** Erschienenes der letzten 90 Tage, neueste zuerst. Kommt aus dem Speicher und ist deshalb auch offline sofort da. */
    val releases: StateFlow<List<Album>>

    /**
     * Prüft höchstens [maxArtists] fällige Künstler und liefert, ob danach noch weitere fällig sind. Abgemeldet oder
     * während eines Rate-Limits passiert nichts.
     */
    suspend fun checkNext(maxArtists: Int): Result<Boolean>
}

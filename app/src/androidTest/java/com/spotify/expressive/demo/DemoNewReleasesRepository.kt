package com.spotify.expressive.demo

import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.repository.NewReleasesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

/** Die Beispielalben, als wären sie in den letzten Wochen erschienen. */
class DemoNewReleasesRepository(data: DemoData) : NewReleasesRepository {

    override val releases = MutableStateFlow(
        data.albums.take(6).mapIndexed { index, album -> album.releasedOn(LocalDate.now().minusDays(index * 9L)) },
    )

    override suspend fun checkNext(maxArtists: Int): Result<Boolean> = Result.success(false)

    private fun Album.releasedOn(day: LocalDate): Album =
        copy(releaseDate = day.toString(), releaseYear = day.year.toString())
}

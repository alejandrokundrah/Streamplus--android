package com.nuvio.app.features.streamplus

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class StreamPlusProfileSummaryTest {

    @Test
    fun `profile counts completed progress and shelf titles`() {
        val summary = spProfileSummary(
            saved = emptyList(),
            shelves = listOf(
                TitleShelf(
                    id = "favorites",
                    name = "Favorites",
                    items = listOf(
                        LibraryItem(id = "movie-1", type = "movie", name = "Movie", savedAtEpochMs = 1L),
                        LibraryItem(id = "series-1", type = "series", name = "Series", savedAtEpochMs = 2L),
                    ),
                ),
            ),
            watched = listOf(
                WatchedItem(
                    id = "watched-movie",
                    type = "movie",
                    name = "Watched movie",
                    markedAtEpochMs = 1L,
                ),
            ),
            progress = listOf(
                WatchProgressEntry(
                    contentType = "series",
                    parentMetaId = "watched-series",
                    parentMetaType = "series",
                    videoId = "episode-1",
                    title = "Watched series",
                    lastPositionMs = 900_000L,
                    durationMs = 1_000_000L,
                    lastUpdatedEpochMs = 2L,
                ),
            ),
            downloads = emptyList(),
        )

        assertEquals(1, summary.moviesWatched)
        assertEquals(1, summary.seriesWatched)
        assertEquals(2, summary.collectionCount)
    }
}

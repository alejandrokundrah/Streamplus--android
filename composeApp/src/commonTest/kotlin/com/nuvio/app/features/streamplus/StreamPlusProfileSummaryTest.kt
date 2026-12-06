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

    @Test
    fun `titles tracked under other type spellings count as watched`() {
        val summary = spProfileSummary(
            saved = listOf(
                LibraryItem(id = "tt1", type = "movie", name = "Seen as film", savedAtEpochMs = 1L),
                LibraryItem(id = "tt2", type = "movie", name = "Unseen", savedAtEpochMs = 2L),
            ),
            watched = listOf(
                WatchedItem(id = "tt1", type = "film", name = "Seen as film", markedAtEpochMs = 3L),
                WatchedItem(id = "tt7", type = "show", name = "A show", season = 1, episode = 1, markedAtEpochMs = 4L),
                WatchedItem(id = "tt8", type = "anime", name = "An anime", season = 1, episode = 1, markedAtEpochMs = 5L),
                WatchedItem(id = "tt9", type = "tvshow", name = "Another show", season = 1, episode = 1, markedAtEpochMs = 6L),
            ),
            progress = emptyList(),
            downloads = emptyList(),
        )

        assertEquals(1, summary.moviesWatched)
        assertEquals(3, summary.seriesWatched)
        assertEquals(listOf("tt2"), summary.watchlist.map { it.preview.id })
    }
}

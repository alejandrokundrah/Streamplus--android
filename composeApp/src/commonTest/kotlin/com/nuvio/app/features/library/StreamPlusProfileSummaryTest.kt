package com.nuvio.app.features.library

import com.nuvio.app.features.streamplus.spProfileSummary
import com.nuvio.app.features.watched.WatchedItem
import kotlin.test.Test
import kotlin.test.assertEquals

class StreamPlusProfileSummaryTest {
    @Test
    fun countsTitlesOnceAndKeepsWatchedOutOfTheWatchlist() {
        val saved = listOf(
            LibraryItem(id = "tt1", type = "movie", name = "Seen", savedAtEpochMs = 1L),
            LibraryItem(id = "tt2", type = "movie", name = "Unseen", savedAtEpochMs = 2L),
        )
        val watched = listOf(
            WatchedItem(id = "tt1", type = "movie", name = "Seen", markedAtEpochMs = 3L),
            WatchedItem(id = "tt9", type = "series", name = "Show", season = 1, episode = 1, markedAtEpochMs = 4L),
            WatchedItem(id = "tt9", type = "series", name = "Show", season = 1, episode = 2, markedAtEpochMs = 5L),
        )

        val summary = spProfileSummary(saved = saved, watched = watched, progress = emptyList(), downloads = emptyList())

        assertEquals(1, summary.moviesWatched)
        assertEquals(1, summary.seriesWatched)
        assertEquals(listOf("tt9", "tt1"), summary.activity.map { it.preview.id })
        assertEquals(listOf("tt2"), summary.watchlist.map { it.preview.id })
        assertEquals(2, summary.favorites.size)
    }
}

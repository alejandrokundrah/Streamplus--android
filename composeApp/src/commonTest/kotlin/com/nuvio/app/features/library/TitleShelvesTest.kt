package com.nuvio.app.features.library

import com.nuvio.app.features.streamplus.decodeShelves
import com.nuvio.app.features.streamplus.encodeShelves
import com.nuvio.app.features.streamplus.toggled
import com.nuvio.app.features.streamplus.withShelf
import com.nuvio.app.features.streamplus.withoutShelf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TitleShelvesTest {
    private val movie = LibraryItem(id = "tt1", type = "movie", name = "One", savedAtEpochMs = 1L)

    @Test
    fun createsTogglesAndRemovesShelves() {
        val shelves = emptyList<com.nuvio.app.features.streamplus.TitleShelf>()
            .withShelf("a", "  Horror ")
            .withShelf("b", "   ")
        assertEquals(listOf("Horror"), shelves.map { it.name })
        val added = shelves.toggled("a", movie)
        assertEquals(listOf("tt1"), added.single().items.map { it.id })
        assertTrue(added.toggled("a", movie).single().items.isEmpty())
        assertTrue(added.withoutShelf("a").isEmpty())
    }

    @Test
    fun survivesStorageRoundTripAndBadPayloads() {
        val shelves = emptyList<com.nuvio.app.features.streamplus.TitleShelf>()
            .withShelf("a", "Horror")
            .toggled("a", movie)
        assertEquals(shelves, decodeShelves(encodeShelves(shelves)))
        assertTrue(decodeShelves("not json").isEmpty())
        assertTrue(decodeShelves(null).isEmpty())
    }
}

package com.nuvio.app.features.home

import com.nuvio.app.features.streamplus.SpHomeFilter
import com.nuvio.app.features.streamplus.matches
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamPlusHomeFilterTest {
    @Test
    fun filtersByContentType() {
        assertTrue(SpHomeFilter.Movies.matches("movie"))
        assertFalse(SpHomeFilter.Movies.matches("series"))
        assertTrue(SpHomeFilter.Series.matches("series"))
        assertTrue(SpHomeFilter.Series.matches("tv"))
        assertFalse(SpHomeFilter.Series.matches("movie"))
        assertTrue(SpHomeFilter.All.matches("channel"))
    }
}

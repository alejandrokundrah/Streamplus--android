package com.nuvio.app.features.addons

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TransientRetryTest {

    @Test
    fun retriesAfterATemporary503AndReturnsTheLaterSuccess() = runTest {
        var calls = 0
        val result = retryOnTransientServerError(delaysMs = listOf(1L, 1L)) {
            calls++
            if (calls < 3) throw HttpStatusException(503, "Request failed with HTTP 503")
            "catalog"
        }

        assertEquals("catalog", result)
        assertEquals(3, calls)
    }

    @Test
    fun givesUpAfterTheLastRetryAndKeepsTheStatusCode() = runTest {
        var calls = 0
        val error = assertFailsWith<HttpStatusException> {
            retryOnTransientServerError(delaysMs = listOf(1L, 1L)) {
                calls++
                throw HttpStatusException(503, "Request failed with HTTP 503")
            }
        }

        assertEquals(503, error.statusCode)
        assertEquals(3, calls)
    }

    @Test
    fun doesNotRetryErrorsThatWillNotChange() = runTest {
        var calls = 0
        assertFailsWith<HttpStatusException> {
            retryOnTransientServerError(delaysMs = listOf(1L, 1L)) {
                calls++
                throw HttpStatusException(404, "Request failed with HTTP 404")
            }
        }

        assertEquals(1, calls)
    }

    @Test
    fun classifiesServerStatuses() {
        assertEquals(true, HttpStatusException(502, "").isTransientServerError)
        assertEquals(true, HttpStatusException(504, "").isTransientServerError)
        assertEquals(false, HttpStatusException(500, "").isTransientServerError)
        assertEquals(true, HttpStatusException(500, "").isServerError)
        assertEquals(false, HttpStatusException(404, "").isServerError)
    }
}

package com.nuvio.app.features.addons

import kotlinx.coroutines.delay

/**
 * A response with a non-success HTTP status. It keeps the status code so callers can tell a
 * server that is briefly unavailable from a request that will never work.
 */
internal class HttpStatusException(
    val statusCode: Int,
    message: String,
) : IllegalStateException(message) {
    /** The server answered but could not serve the request right now. Trying again may work. */
    val isTransientServerError: Boolean
        get() = statusCode == 502 || statusCode == 503 || statusCode == 504

    val isServerError: Boolean
        get() = statusCode in 500..599
}

internal val TransientRetryDelaysMs: List<Long> = listOf(600L, 1_800L)

/**
 * Runs [block], and if it fails because the server was briefly unavailable (502, 503 or 504), waits
 * and tries again, once per entry in [delaysMs]. Any other failure is thrown straight away.
 */
internal suspend fun <T> retryOnTransientServerError(
    delaysMs: List<Long> = TransientRetryDelaysMs,
    block: suspend () -> T,
): T {
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (error: HttpStatusException) {
            if (!error.isTransientServerError || attempt >= delaysMs.size) throw error
            delay(delaysMs[attempt])
            attempt++
        }
    }
}

internal suspend fun fetchAddonResponseText(
    url: String,
    forceRefresh: Boolean = false,
): String =
    if (forceRefresh) {
        httpGetTextWithHeaders(
            url = url,
            headers = mapOf("Cache-Control" to "no-cache"),
        )
    } else {
        httpGetText(url)
    }

package com.nuvio.app.core.auth

import com.nuvio.app.core.network.AppwriteException

private val invalidSessionMarkers = listOf(
    "session not found",
    "session_not_found",
    "user_session_not_found",
    "invalid session",
    "invalid token",
    "invalid jwt",
    "user not found",
    "user_not_found",
    "user does not exist",
    "missing scopes",
    "general_unauthorized_scope",
    "user_unauthorized",
)

internal inline fun <reified T : Throwable> Throwable.findCause(): T? {
    var current: Throwable? = this
    while (current != null) {
        if (current is T) return current
        current = current.cause
    }
    return null
}

internal fun Throwable.isJwtExpiredError(): Boolean = "jwt expired" in authMessages()

internal fun Throwable.isInvalidSessionError(): Boolean {
    val appwriteError = findCause<AppwriteException>()
    if (appwriteError?.statusCode == 401) return true
    val messages = authMessages()
    return invalidSessionMarkers.any(messages::contains) || isDeletedAccountError()
}

internal fun Throwable.isInvalidRefreshError(): Boolean = isInvalidSessionError()

internal fun Throwable.isDeletedAccountError(): Boolean {
    val messages = authMessages()
    return (
        "user" in messages &&
            ("does not exist" in messages || "not found" in messages || "deleted" in messages)
        )
}

private fun Throwable.authMessages(): String = buildString {
    var current: Throwable? = this@authMessages
    while (current != null) {
        append(current.message.orEmpty())
        append(' ')
        if (current is AppwriteException) {
            append(current.type.orEmpty())
            append(' ')
        }
        current = current.cause
    }
}.lowercase()

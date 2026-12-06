package com.nuvio.app.core.auth

internal expect object AuthStorage {
    fun loadAnonymousUserId(): String?
    fun saveAnonymousUserId(userId: String)
    fun clearAnonymousUserId()
    fun loadAppwriteSession(): String?
    fun saveAppwriteSession(session: String)
    fun clearAppwriteSession()
    fun loadFlag(key: String): Boolean
    fun saveFlag(key: String, value: Boolean)
}

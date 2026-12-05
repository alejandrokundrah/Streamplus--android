package com.nuvio.app.features.streamplus

/** Device local storage for [TitleShelf] lists, one entry per profile. */
internal expect object TitleShelfStorage {
    fun loadPayload(): String?
    fun savePayload(payload: String)
}

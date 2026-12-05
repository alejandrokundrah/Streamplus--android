package com.nuvio.app.features.streamplus

import com.nuvio.app.features.library.LibraryItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A user made list of movies and series, shown as a card under "My Collections". */
@Serializable
internal data class TitleShelf(
    val id: String,
    val name: String,
    val items: List<LibraryItem> = emptyList(),
)

internal fun shelfItemKey(item: LibraryItem): String = "${item.type}:${item.id}"

internal fun List<TitleShelf>.withShelf(id: String, name: String): List<TitleShelf> {
    val trimmed = name.trim()
    return if (trimmed.isEmpty()) this else this + TitleShelf(id = id, name = trimmed)
}

internal fun List<TitleShelf>.withoutShelf(id: String): List<TitleShelf> = filterNot { it.id == id }

/** Adds the title to the shelf, or removes it when it is already there. */
internal fun List<TitleShelf>.toggled(shelfId: String, item: LibraryItem): List<TitleShelf> = map { shelf ->
    if (shelf.id != shelfId) return@map shelf
    val key = shelfItemKey(item)
    val without = shelf.items.filterNot { shelfItemKey(it) == key }
    shelf.copy(items = if (without.size == shelf.items.size) listOf(item) + shelf.items else without)
}

private val shelfJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun encodeShelves(shelves: List<TitleShelf>): String = shelfJson.encodeToString(shelves)

internal fun decodeShelves(payload: String?): List<TitleShelf> =
    if (payload.isNullOrBlank()) {
        emptyList()
    } else {
        runCatching { shelfJson.decodeFromString<List<TitleShelf>>(payload) }.getOrDefault(emptyList())
    }

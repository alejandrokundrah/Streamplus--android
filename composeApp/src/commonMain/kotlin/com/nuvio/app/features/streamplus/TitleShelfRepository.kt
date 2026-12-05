package com.nuvio.app.features.streamplus

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

internal data class TitleShelvesState(
    val profileId: Int? = null,
    val shelves: List<TitleShelf> = emptyList(),
)

/** Shelves stay on this device; they are not synced to the account. */
internal object TitleShelfRepository {
    private val _state = MutableStateFlow(TitleShelvesState())
    val state: StateFlow<TitleShelvesState> = _state.asStateFlow()

    /** Reads the active profile's shelves from disk. Safe to call again after a profile or account change. */
    fun reload() {
        _state.value = TitleShelvesState(
            profileId = ProfileRepository.activeProfileId,
            shelves = decodeShelves(TitleShelfStorage.loadPayload()),
        )
    }

    fun create(name: String): String? {
        val id = "shelf_${Random.nextLong().toULong()}"
        update { it.withShelf(id, name) }
        return id.takeIf { created -> _state.value.shelves.any { it.id == created } }
    }

    fun delete(shelfId: String) = update { it.withoutShelf(shelfId) }

    fun toggle(shelfId: String, item: LibraryItem) = update { it.toggled(shelfId, item) }

    private fun update(change: (List<TitleShelf>) -> List<TitleShelf>) {
        if (_state.value.profileId != ProfileRepository.activeProfileId) reload()
        val shelves = change(_state.value.shelves)
        _state.value = _state.value.copy(shelves = shelves)
        TitleShelfStorage.savePayload(encodeShelves(shelves))
    }
}

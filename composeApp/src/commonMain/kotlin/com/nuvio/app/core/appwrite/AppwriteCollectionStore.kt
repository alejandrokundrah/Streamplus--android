package com.nuvio.app.core.appwrite

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
internal data class RevisionedEntry<T>(val rev: Long, val value: T)

@Serializable
internal data class CollectionDoc<T>(
    val rev: Long = 0,
    val entries: List<RevisionedEntry<T>> = emptyList(),
    /** Recently deleted entries, so other devices can learn about deletions. */
    val removed: List<RevisionedEntry<T>> = emptyList(),
)

internal class RemovedOrChanged<T>(val rev: Long, val value: T, val deleted: Boolean)

/**
 * A synced list of items stored as one Appwrite document per profile. Every change gets a
 * increasing revision number, which doubles as the "delta cursor" the sync code expects.
 */
internal class AppwriteCollectionStore<T>(
    private val name: String,
    itemSerializer: KSerializer<T>,
    private val keyOf: (T) -> String,
    private val maxRemoved: Int = 300,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val docSerializer = CollectionDoc.serializer(itemSerializer)

    private fun kind(profileId: Int) = "${name}_$profileId"

    suspend fun load(profileId: Int): CollectionDoc<T> {
        val entry = AppwriteUserData.read(kind(profileId)) ?: return CollectionDoc()
        return runCatching { json.decodeFromString(docSerializer, entry.payload) }.getOrDefault(CollectionDoc())
    }

    suspend fun items(profileId: Int): List<T> = load(profileId).entries.map { it.value }

    suspend fun cursor(profileId: Int): Long = load(profileId).rev

    suspend fun changesSince(profileId: Int, since: Long, limit: Int): List<RemovedOrChanged<T>> {
        val doc = load(profileId)
        return (doc.entries.filter { it.rev > since }.map { RemovedOrChanged(it.rev, it.value, false) } +
            doc.removed.filter { it.rev > since }.map { RemovedOrChanged(it.rev, it.value, true) })
            .sortedBy { it.rev }
            .take(limit)
    }

    /** Read-modify-write; the last writer wins if two devices change at the same moment. */
    suspend fun mutate(profileId: Int, upserts: Collection<T> = emptyList(), deletes: Collection<T> = emptyList()) {
        if (upserts.isEmpty() && deletes.isEmpty()) return
        val doc = load(profileId)
        var rev = doc.rev
        val entries = doc.entries.associateBy { keyOf(it.value) }.toMutableMap()
        val removed = doc.removed.associateBy { keyOf(it.value) }.toMutableMap()
        for (item in upserts) {
            val key = keyOf(item)
            entries[key] = RevisionedEntry(++rev, item)
            removed.remove(key)
        }
        for (item in deletes) {
            val key = keyOf(item)
            val existing = entries.remove(key)
            removed[key] = RevisionedEntry(++rev, existing?.value ?: item)
        }
        val next = CollectionDoc(
            rev = rev,
            entries = entries.values.toList(),
            removed = removed.values.sortedByDescending { it.rev }.take(maxRemoved),
        )
        AppwriteUserData.write(kind(profileId), json.encodeToString(docSerializer, next))
    }
}

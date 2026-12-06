package com.nuvio.app.features.watching.sync

import com.nuvio.app.core.appwrite.AppwriteCollectionStore
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.normalizeWatchedMarkedAtEpochMs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object AppwriteWatchedSyncAdapter : WatchedSyncAdapter {
    private val store = AppwriteCollectionStore(
        name = "watched",
        itemSerializer = WatchedSyncItem.serializer(),
        keyOf = { "${it.contentId}|${it.season}|${it.episode}" },
    )

    private fun WatchedSyncItem.toItem() = WatchedItem(
        id = contentId,
        type = contentType,
        name = title,
        season = season,
        episode = episode,
        markedAtEpochMs = normalizeWatchedMarkedAtEpochMs(watchedAt),
    )

    override suspend fun getDeltaCursor(profileId: Int): Long = store.cursor(profileId)

    override suspend fun pullDelta(profileId: Int, sinceEventId: Long, limit: Int): List<WatchedDeltaEvent> =
        store.changesSince(profileId, sinceEventId, limit).map { change ->
            val item = change.value
            WatchedDeltaEvent(
                eventId = change.rev,
                operation = if (change.deleted) "delete" else "upsert",
                contentId = item.contentId,
                contentType = item.contentType,
                title = item.title,
                season = item.season,
                episode = item.episode,
                watchedAt = item.watchedAt,
            )
        }

    override suspend fun pull(profileId: Int, pageSize: Int): List<WatchedItem> =
        store.items(profileId).map { it.toItem() }

    override suspend fun push(profileId: Int, items: Collection<WatchedItem>) {
        store.mutate(
            profileId,
            upserts = items.map { item ->
                WatchedSyncItem(
                    contentId = item.id,
                    contentType = item.type,
                    title = item.name,
                    season = item.season,
                    episode = item.episode,
                    watchedAt = normalizeWatchedMarkedAtEpochMs(item.markedAtEpochMs),
                )
            },
        )
    }

    override suspend fun delete(profileId: Int, items: Collection<WatchedItem>) {
        store.mutate(
            profileId,
            deletes = items.map { WatchedSyncItem(contentId = it.id, contentType = it.type, season = it.season, episode = it.episode) },
        )
    }
}

@Serializable
internal data class WatchedSyncItem(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    @SerialName("watched_at") val watchedAt: Long = 0,
)


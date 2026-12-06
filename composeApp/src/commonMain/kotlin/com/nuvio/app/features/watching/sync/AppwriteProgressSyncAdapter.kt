package com.nuvio.app.features.watching.sync

import com.nuvio.app.core.appwrite.AppwriteCollectionStore
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.resolvedProgressKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object AppwriteProgressSyncAdapter : ProgressSyncAdapter {
    private val store = AppwriteCollectionStore(
        name = "progress",
        itemSerializer = WatchProgressSyncEntry.serializer(),
        keyOf = { it.progressKey },
    )

    private fun WatchProgressSyncEntry.toRecord() = ProgressSyncRecord(
        progressKey = progressKey,
        contentId = contentId,
        contentType = contentType,
        videoId = videoId,
        season = season,
        episode = episode,
        position = position,
        duration = duration,
        lastWatched = lastWatched,
    )

    override suspend fun getDeltaCursor(profileId: Int): Long = store.cursor(profileId)

    override suspend fun pullDelta(profileId: Int, sinceEventId: Long, limit: Int): List<ProgressDeltaEvent> =
        store.changesSince(profileId, sinceEventId, limit).map { change ->
            val e = change.value
            ProgressDeltaEvent(
                eventId = change.rev,
                operation = if (change.deleted) "delete" else "upsert",
                progressKey = e.progressKey,
                contentId = e.contentId,
                contentType = e.contentType,
                videoId = e.videoId,
                season = e.season,
                episode = e.episode,
                position = e.position,
                duration = e.duration,
                lastWatched = e.lastWatched,
            )
        }

    override suspend fun pull(profileId: Int, sinceLastWatched: Long?, limit: Int?): List<ProgressSyncRecord> =
        store.items(profileId)
            .filter { sinceLastWatched == null || it.lastWatched > sinceLastWatched }
            .sortedByDescending { it.lastWatched }
            .let { list -> if (limit != null) list.take(limit) else list }
            .map { it.toRecord() }

    override suspend fun push(profileId: Int, entries: Collection<WatchProgressEntry>) {
        store.mutate(
            profileId,
            upserts = entries.map { entry ->
                WatchProgressSyncEntry(
                    contentId = entry.parentMetaId,
                    contentType = entry.contentType,
                    videoId = entry.videoId,
                    season = entry.seasonNumber,
                    episode = entry.episodeNumber,
                    position = entry.lastPositionMs,
                    duration = entry.durationMs,
                    lastWatched = entry.lastUpdatedEpochMs,
                    progressKey = entry.resolvedProgressKey(),
                )
            },
        )
    }

    override suspend fun delete(profileId: Int, entries: Collection<WatchProgressEntry>) {
        store.mutate(
            profileId,
            deletes = entries.map {
                WatchProgressSyncEntry(
                    contentId = it.parentMetaId,
                    contentType = it.contentType,
                    videoId = it.videoId,
                    progressKey = it.resolvedProgressKey(),
                )
            },
        )
    }
}

@Serializable
internal data class WatchProgressSyncEntry(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
    @SerialName("video_id") val videoId: String,
    val season: Int? = null,
    val episode: Int? = null,
    val position: Long = 0,
    val duration: Long = 0,
    @SerialName("last_watched") val lastWatched: Long = 0,
    @SerialName("progress_key") val progressKey: String = "",
)

package com.nuvio.app.features.watching.sync

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteQuery
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.resolvedProgressKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

object SupabaseProgressSyncAdapter : ProgressSyncAdapter {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun getDeltaCursor(profileId: Int): Long {
        val userId = AuthRepository.state.value.userId ?: return 0L
        val row = AppwriteClient.listRows(
            tableId = AppwriteConfig.TABLE_WATCH_PROGRESS,
            queries = listOf(
                AppwriteQuery.equal("userId", userId),
                AppwriteQuery.equal("profileId", profileId),
                AppwriteQuery.orderDesc("updatedAt"),
                AppwriteQuery.limit(1),
            ),
        ).firstOrNull() ?: return 0L
        return row["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
    }

    override suspend fun pullDelta(
        profileId: Int,
        sinceEventId: Long,
        limit: Int,
    ): List<ProgressDeltaEvent> {
        val userId = AuthRepository.state.value.userId ?: return emptyList()
        return AppwriteClient.listRows(
            tableId = AppwriteConfig.TABLE_WATCH_PROGRESS,
            queries = listOf(
                AppwriteQuery.equal("userId", userId),
                AppwriteQuery.equal("profileId", profileId),
                AppwriteQuery.greaterThan("updatedAt", sinceEventId),
                AppwriteQuery.limit(limit),
            ),
        ).mapNotNull { row ->
            val updatedAt = row["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
            val payload = row["payloadJson"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val entry = runCatching { json.decodeFromString<WatchProgressSyncEntry>(payload) }.getOrNull()
                ?: return@mapNotNull null
            ProgressDeltaEvent(
                eventId = updatedAt,
                operation = "upsert",
                progressKey = entry.progressKey,
                contentId = entry.contentId,
                contentType = entry.contentType,
                videoId = entry.videoId,
                season = entry.season,
                episode = entry.episode,
                position = entry.position,
                duration = entry.duration,
                lastWatched = entry.lastWatched,
            )
        }
    }

    override suspend fun pull(
        profileId: Int,
        sinceLastWatched: Long?,
        limit: Int?,
    ): List<ProgressSyncRecord> {
        val userId = AuthRepository.state.value.userId ?: return emptyList()
        val pageLimit = limit ?: 100
        val results = mutableListOf<ProgressSyncRecord>()
        var offset = 0
        while (true) {
            val queries = buildList {
                add(AppwriteQuery.equal("userId", userId))
                add(AppwriteQuery.equal("profileId", profileId))
                if (sinceLastWatched != null) {
                    add(AppwriteQuery.greaterThan("updatedAt", sinceLastWatched))
                }
                add(AppwriteQuery.limit(pageLimit))
                add(AppwriteQuery.offset(offset))
            }
            val rows = AppwriteClient.listRows(AppwriteConfig.TABLE_WATCH_PROGRESS, queries)
            for (row in rows) {
                val payload = row["payloadJson"]?.jsonPrimitive?.content ?: continue
                val entry = runCatching { json.decodeFromString<WatchProgressSyncEntry>(payload) }.getOrNull() ?: continue
                results += ProgressSyncRecord(
                    progressKey = entry.progressKey,
                    contentId = entry.contentId,
                    contentType = entry.contentType,
                    videoId = entry.videoId,
                    season = entry.season,
                    episode = entry.episode,
                    position = entry.position,
                    duration = entry.duration,
                    lastWatched = entry.lastWatched,
                )
            }
            if (rows.size < pageLimit || limit != null) break
            offset += pageLimit
        }
        return results
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun push(
        profileId: Int,
        entries: Collection<WatchProgressEntry>,
    ) {
        val userId = AuthRepository.state.value.userId ?: return
        val now = Clock.System.now().toEpochMilliseconds()
        for (entry in entries) {
            val progressKey = entry.resolvedProgressKey().take(256)
            val syncEntry = WatchProgressSyncEntry(
                contentId = entry.parentMetaId,
                contentType = entry.contentType,
                videoId = entry.videoId,
                season = entry.seasonNumber,
                episode = entry.episodeNumber,
                position = entry.lastPositionMs,
                duration = entry.durationMs,
                lastWatched = entry.lastUpdatedEpochMs,
                progressKey = progressKey,
            )
            val data = buildJsonObject {
                put("userId", userId)
                put("profileId", profileId)
                put("progressKey", progressKey)
                put("payloadJson", json.encodeToString(syncEntry))
                put("updatedAt", maxOf(now, entry.lastUpdatedEpochMs))
            }
            val existing = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_WATCH_PROGRESS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.equal("progressKey", progressKey),
                    AppwriteQuery.limit(1),
                ),
            ).firstOrNull()
            val existingId = existing?.get("\$id")?.jsonPrimitive?.content
            if (!existingId.isNullOrBlank()) {
                AppwriteClient.updateRow(AppwriteConfig.TABLE_WATCH_PROGRESS, existingId, data)
            } else {
                AppwriteClient.createRow(AppwriteConfig.TABLE_WATCH_PROGRESS, data, userId)
            }
        }
    }

    override suspend fun delete(
        profileId: Int,
        entries: Collection<WatchProgressEntry>,
    ) {
        val userId = AuthRepository.state.value.userId ?: return
        for (entry in entries) {
            val progressKey = entry.resolvedProgressKey().take(256)
            AppwriteClient.deleteMatchingRows(
                tableId = AppwriteConfig.TABLE_WATCH_PROGRESS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.equal("progressKey", progressKey),
                ),
            )
        }
    }

}

@Serializable
private data class WatchProgressSyncEntry(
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

@Serializable
private data class WatchProgressDeltaSyncEntry(
    @SerialName("event_id") val eventId: Long,
    val operation: String,
    @SerialName("progress_key") val progressKey: String,
    @SerialName("content_id") val contentId: String = "",
    @SerialName("content_type") val contentType: String = "",
    @SerialName("video_id") val videoId: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val position: Long = 0,
    val duration: Long = 0,
    @SerialName("last_watched") val lastWatched: Long = 0,
)

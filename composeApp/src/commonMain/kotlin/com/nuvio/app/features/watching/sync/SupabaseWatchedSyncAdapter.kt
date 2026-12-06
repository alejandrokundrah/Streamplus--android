package com.nuvio.app.features.watching.sync

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteQuery
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.normalizeWatchedMarkedAtEpochMs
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

object SupabaseWatchedSyncAdapter : WatchedSyncAdapter {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun watchedItemKey(contentId: String, season: Int?, episode: Int?): String =
        "$contentId:${season ?: -1}:${episode ?: -1}".take(256)

    override suspend fun getDeltaCursor(profileId: Int): Long {
        val userId = AuthRepository.state.value.userId ?: return 0L
        val row = AppwriteClient.listRows(
            tableId = AppwriteConfig.TABLE_WATCHED_ITEMS,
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
    ): List<WatchedDeltaEvent> {
        val userId = AuthRepository.state.value.userId ?: return emptyList()
        return AppwriteClient.listRows(
            tableId = AppwriteConfig.TABLE_WATCHED_ITEMS,
            queries = listOf(
                AppwriteQuery.equal("userId", userId),
                AppwriteQuery.equal("profileId", profileId),
                AppwriteQuery.greaterThan("updatedAt", sinceEventId),
                AppwriteQuery.limit(limit),
            ),
        ).mapNotNull { row ->
            val updatedAt = row["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
            val payload = row["payloadJson"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val item = runCatching { json.decodeFromString<WatchedSyncItem>(payload) }.getOrNull()
                ?: return@mapNotNull null
            WatchedDeltaEvent(
                eventId = updatedAt,
                operation = "upsert",
                contentId = item.contentId,
                contentType = item.contentType,
                title = item.title,
                season = item.season,
                episode = item.episode,
                watchedAt = item.watchedAt,
            )
        }
    }

    override suspend fun pull(
        profileId: Int,
        pageSize: Int,
    ): List<WatchedItem> {
        val userId = AuthRepository.state.value.userId ?: return emptyList()
        val serverItems = mutableListOf<WatchedSyncItem>()
        var offset = 0

        while (true) {
            val rows = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_WATCHED_ITEMS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.limit(pageSize),
                    AppwriteQuery.offset(offset),
                ),
            )
            val pageItems = rows.mapNotNull { row ->
                val payload = row["payloadJson"]?.jsonPrimitive?.content ?: return@mapNotNull null
                runCatching { json.decodeFromString<WatchedSyncItem>(payload) }.getOrNull()
            }
            serverItems += pageItems

            if (rows.size < pageSize) break
            offset += pageSize
        }

        return serverItems.map { syncItem ->
            WatchedItem(
                id = syncItem.contentId,
                type = syncItem.contentType,
                name = syncItem.title,
                season = syncItem.season,
                episode = syncItem.episode,
                markedAtEpochMs = normalizeWatchedMarkedAtEpochMs(syncItem.watchedAt),
            )
        }
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun push(
        profileId: Int,
        items: Collection<WatchedItem>,
    ) {
        val userId = AuthRepository.state.value.userId ?: return
        val now = Clock.System.now().toEpochMilliseconds()
        for (item in items) {
            val itemKey = watchedItemKey(item.id, item.season, item.episode)
            val syncItem = WatchedSyncItem(
                contentId = item.id,
                contentType = item.type,
                title = item.name,
                season = item.season,
                episode = item.episode,
                watchedAt = normalizeWatchedMarkedAtEpochMs(item.markedAtEpochMs),
            )
            val data = buildJsonObject {
                put("userId", userId)
                put("profileId", profileId)
                put("itemKey", itemKey)
                put("payloadJson", json.encodeToString(syncItem))
                put("updatedAt", now)
            }
            val existing = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_WATCHED_ITEMS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.equal("itemKey", itemKey),
                    AppwriteQuery.limit(1),
                ),
            ).firstOrNull()
            val existingId = existing?.get("\$id")?.jsonPrimitive?.content
            if (!existingId.isNullOrBlank()) {
                AppwriteClient.updateRow(AppwriteConfig.TABLE_WATCHED_ITEMS, existingId, data)
            } else {
                AppwriteClient.createRow(AppwriteConfig.TABLE_WATCHED_ITEMS, data, userId)
            }
        }
    }

    override suspend fun delete(
        profileId: Int,
        items: Collection<WatchedItem>,
    ) {
        val userId = AuthRepository.state.value.userId ?: return
        for (item in items) {
            val itemKey = watchedItemKey(item.id, item.season, item.episode)
            AppwriteClient.deleteMatchingRows(
                tableId = AppwriteConfig.TABLE_WATCHED_ITEMS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.equal("itemKey", itemKey),
                ),
            )
        }
    }
}

@Serializable
private data class WatchedSyncItem(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    @SerialName("watched_at") val watchedAt: Long = 0,
)

@Serializable
private data class WatchedDeltaSyncItem(
    @SerialName("event_id") val eventId: Long,
    val operation: String,
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    @SerialName("watched_at") val watchedAt: Long = 0,
)

@Serializable
private data class WatchedDeleteKey(
    @SerialName("content_id") val contentId: String,
    val season: Int? = null,
    val episode: Int? = null,
)

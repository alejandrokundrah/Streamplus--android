package com.nuvio.app.features.library.sync

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteQuery
import com.nuvio.app.features.home.PosterShape
import com.nuvio.app.features.library.LibraryItem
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

object SupabaseLibrarySyncAdapter : LibrarySyncAdapter {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun pullSnapshot(
        profileId: Int,
        pageSize: Int,
    ): List<LibraryItem> {
        val userId = AuthRepository.state.value.userId ?: return emptyList()
        return collectOffsetPages(pageSize) { limit, offset ->
            AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_LIBRARY_ITEMS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.limit(limit),
                    AppwriteQuery.offset(offset),
                ),
            ).mapNotNull { row ->
                val payload = row["payloadJson"]?.jsonPrimitive?.content ?: return@mapNotNull null
                runCatching { json.decodeFromString<LibrarySyncItem>(payload).toLibraryItem() }.getOrNull()
            }
        }
    }

    override suspend fun getDeltaCursor(profileId: Int): Long {
        val userId = AuthRepository.state.value.userId ?: return 0L
        val row = AppwriteClient.listRows(
            tableId = AppwriteConfig.TABLE_LIBRARY_ITEMS,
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
    ): List<LibraryDeltaEvent> {
        val userId = AuthRepository.state.value.userId ?: return emptyList()
        return AppwriteClient.listRows(
            tableId = AppwriteConfig.TABLE_LIBRARY_ITEMS,
            queries = listOf(
                AppwriteQuery.equal("userId", userId),
                AppwriteQuery.equal("profileId", profileId),
                AppwriteQuery.greaterThan("updatedAt", sinceEventId),
                AppwriteQuery.limit(limit),
            ),
        ).mapNotNull { row ->
            val updatedAt = row["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
            val payload = row["payloadJson"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val item = runCatching { json.decodeFromString<LibrarySyncItem>(payload).toLibraryItem() }.getOrNull()
                ?: return@mapNotNull null
            LibraryDeltaEvent(
                eventId = updatedAt,
                operation = "upsert",
                item = item,
            )
        }
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun pushItems(
        profileId: Int,
        items: Collection<LibraryItem>,
    ) {
        val userId = AuthRepository.state.value.userId ?: return
        val now = Clock.System.now().toEpochMilliseconds()
        for (item in items) {
            val itemKey = "${item.type}:${item.id}".take(256)
            val data = buildJsonObject {
                put("userId", userId)
                put("profileId", profileId)
                put("itemKey", itemKey)
                put("payloadJson", json.encodeToString(item.toSyncItem()))
                put("updatedAt", now)
            }
            val existing = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_LIBRARY_ITEMS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.equal("itemKey", itemKey),
                    AppwriteQuery.limit(1),
                ),
            ).firstOrNull()
            val existingId = existing?.get("\$id")?.jsonPrimitive?.content
            if (!existingId.isNullOrBlank()) {
                AppwriteClient.updateRow(AppwriteConfig.TABLE_LIBRARY_ITEMS, existingId, data)
            } else {
                AppwriteClient.createRow(AppwriteConfig.TABLE_LIBRARY_ITEMS, data, userId)
            }
        }
    }

    override suspend fun deleteItems(
        profileId: Int,
        keys: Collection<LibrarySyncKey>,
    ) {
        val userId = AuthRepository.state.value.userId ?: return
        for (key in keys) {
            val itemKey = "${key.contentType}:${key.contentId}".take(256)
            AppwriteClient.deleteMatchingRows(
                tableId = AppwriteConfig.TABLE_LIBRARY_ITEMS,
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
internal data class LibrarySyncItem(
    @SerialName("content_id") override val contentId: String,
    @SerialName("content_type") override val contentType: String,
    override val name: String = "",
    override val poster: String? = null,
    @SerialName("poster_shape") override val posterShape: String = "POSTER",
    override val background: String? = null,
    override val logo: String? = null,
    override val description: String? = null,
    @SerialName("release_info") override val releaseInfo: String? = null,
    @SerialName("imdb_rating") override val imdbRating: Float? = null,
    override val genres: List<String> = emptyList(),
    @SerialName("addon_base_url") override val addonBaseUrl: String? = null,
    @SerialName("added_at") override val addedAt: Long = 0,
) : LibrarySyncFields

@Serializable
internal data class LibraryDeltaSyncItem(
    @SerialName("event_id") val eventId: Long,
    val operation: String,
    @SerialName("content_id") override val contentId: String,
    @SerialName("content_type") override val contentType: String,
    override val name: String = "",
    override val poster: String? = null,
    @SerialName("poster_shape") override val posterShape: String = "POSTER",
    override val background: String? = null,
    override val logo: String? = null,
    override val description: String? = null,
    @SerialName("release_info") override val releaseInfo: String? = null,
    @SerialName("imdb_rating") override val imdbRating: Float? = null,
    override val genres: List<String> = emptyList(),
    @SerialName("addon_base_url") override val addonBaseUrl: String? = null,
    @SerialName("added_at") override val addedAt: Long = 0,
) : LibrarySyncFields

internal interface LibrarySyncFields {
    val contentId: String
    val contentType: String
    val name: String
    val poster: String?
    val posterShape: String
    val background: String?
    val logo: String?
    val description: String?
    val releaseInfo: String?
    val imdbRating: Float?
    val genres: List<String>
    val addonBaseUrl: String?
    val addedAt: Long
}

internal fun LibrarySyncFields.toLibraryItem(): LibraryItem =
    LibraryItem(
        id = contentId,
        type = contentType,
        name = name,
        poster = poster,
        banner = background,
        logo = logo,
        description = description,
        releaseInfo = releaseInfo,
        imdbRating = imdbRating?.toString(),
        genres = genres,
        posterShape = posterShape.toPosterShape(),
        addonBaseUrl = addonBaseUrl,
        savedAtEpochMs = addedAt,
    )

internal fun LibraryItem.toSyncItem(): LibrarySyncItem =
    LibrarySyncItem(
        contentId = id,
        contentType = type,
        name = name,
        poster = poster,
        posterShape = posterShape.toSyncName(),
        background = banner,
        logo = logo,
        description = description,
        releaseInfo = releaseInfo,
        imdbRating = imdbRating?.toFloatOrNull(),
        genres = genres,
        addonBaseUrl = addonBaseUrl,
        addedAt = savedAtEpochMs,
    )

private fun String.toPosterShape(): PosterShape =
    when (trim().uppercase()) {
        "LANDSCAPE" -> PosterShape.Landscape
        "SQUARE" -> PosterShape.Square
        else -> PosterShape.Poster
    }

private fun PosterShape.toSyncName(): String =
    when (this) {
        PosterShape.Poster -> "POSTER"
        PosterShape.Square -> "SQUARE"
        PosterShape.Landscape -> "LANDSCAPE"
    }

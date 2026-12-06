package com.nuvio.app.features.calendar

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteQuery
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

internal const val CALENDAR_PUSH_BATCH_SIZE = 100

@Serializable
data class CalendarRemoteSeries(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String = "series",
    val name: String = "",
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val episodes: List<CalendarEpisode> = emptyList(),
    @SerialName("fetched_at") val fetchedAt: Long,
    @SerialName("next_refresh_at") val nextRefreshAt: Long,
    @SerialName("updated_at") val updatedAt: String,
) {
    fun toCalendarSeries(): CalendarSeries = CalendarSeries(
        contentId = contentId,
        contentType = contentType,
        name = name,
        poster = poster,
        background = background,
        logo = logo,
        episodes = episodes,
        fetchedAt = fetchedAt,
        nextRefreshAt = nextRefreshAt,
    )
}

private val pushJson = Json {
    encodeDefaults = true
    explicitNulls = false
}

internal fun encodeCalendarPush(series: List<CalendarSeries>): JsonElement =
    pushJson.encodeToJsonElement(ListSerializer(CalendarSeries.serializer()), series)

internal object CalendarSync {
    private val pullJson = Json { ignoreUnknownKeys = true }

    suspend fun pull(profileId: Int, since: String?): List<CalendarRemoteSeries> {
        val userId = AuthRepository.state.value.userId ?: return emptyList()
        val row = AppwriteClient.listRows(
            tableId = AppwriteConfig.TABLE_CALENDAR_SERIES,
            queries = listOf(
                AppwriteQuery.equal("userId", userId),
                AppwriteQuery.equal("profileId", profileId),
                AppwriteQuery.limit(1),
            ),
        ).firstOrNull() ?: return emptyList()
        val seriesStr = row["seriesJson"]?.jsonPrimitive?.content ?: return emptyList()
        return runCatching {
            pullJson.decodeFromString<List<CalendarRemoteSeries>>(seriesStr)
        }.getOrDefault(emptyList())
    }

    @OptIn(ExperimentalTime::class)
    suspend fun push(profileId: Int, series: List<CalendarSeries>) {
        val userId = AuthRepository.state.value.userId ?: return
        val now = Clock.System.now().toString()
        val remoteSeries = series.map { item ->
            CalendarRemoteSeries(
                contentId = item.contentId,
                contentType = item.contentType,
                name = item.name,
                poster = item.poster,
                background = item.background,
                logo = item.logo,
                episodes = item.episodes,
                fetchedAt = item.fetchedAt,
                nextRefreshAt = item.nextRefreshAt,
                updatedAt = now,
            )
        }
        val data = buildJsonObject {
            put("userId", userId)
            put("profileId", profileId)
            put("seriesJson", pushJson.encodeToString(remoteSeries))
            put("updatedAt", now)
        }
        AppwriteClient.upsertProfileRow(
            tableId = AppwriteConfig.TABLE_CALENDAR_SERIES,
            userId = userId,
            profileId = profileId,
            data = data,
        )
    }
}

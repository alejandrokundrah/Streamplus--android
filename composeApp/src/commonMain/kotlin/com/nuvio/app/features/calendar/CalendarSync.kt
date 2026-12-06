package com.nuvio.app.features.calendar

import com.nuvio.app.core.appwrite.AppwriteUserData
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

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
    private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val listSerializer = ListSerializer(CalendarRemoteSeries.serializer())
    private fun kind(profileId: Int) = "calendar_$profileId"

    private suspend fun load(profileId: Int): List<CalendarRemoteSeries> =
        AppwriteUserData.read(kind(profileId))?.let {
            runCatching { codec.decodeFromString(listSerializer, it.payload) }.getOrNull()
        }.orEmpty()

    suspend fun pull(profileId: Int, since: String?): List<CalendarRemoteSeries> =
        load(profileId).filter { since == null || it.updatedAt > since }

    suspend fun push(profileId: Int, series: List<CalendarSeries>) {
        if (series.isEmpty()) return
        val now = kotlin.time.Clock.System.now().toString()
        val byKey = load(profileId).associateBy { "${it.contentType}|${it.contentId}" }.toMutableMap()
        series.forEach { s ->
            byKey["${s.contentType}|${s.contentId}"] = CalendarRemoteSeries(
                contentId = s.contentId,
                contentType = s.contentType,
                name = s.name,
                poster = s.poster,
                background = s.background,
                logo = s.logo,
                episodes = s.episodes,
                fetchedAt = s.fetchedAt,
                nextRefreshAt = s.nextRefreshAt,
                updatedAt = now,
            )
        }
        AppwriteUserData.write(kind(profileId), codec.encodeToString(listSerializer, byKey.values.toList()))
    }
}

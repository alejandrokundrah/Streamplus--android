package com.nuvio.app.features.streamplus

import com.nuvio.app.features.downloads.DownloadItem
import com.nuvio.app.features.downloads.DownloadStatus
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.toMetaPreview
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.watchedItemTypeAliases
import com.nuvio.app.features.watchprogress.WatchProgressEntry

internal data class SpProfileTitle(
    val preview: MetaPreview,
    val imageUrl: String?,
) {
    val key: String get() = titleKey(preview.type, preview.id)
}

internal data class SpProfileSummary(
    val moviesWatched: Int,
    val seriesWatched: Int,
    val collectionCount: Int,
    val activity: List<SpProfileTitle>,
    val favorites: List<SpProfileTitle>,
    /** Saved titles with no watch history yet. */
    val watchlist: List<SpProfileTitle>,
    val downloads: List<SpProfileTitle>,
)

private const val ActivityLimit = 40

/**
 * Collapses the spellings the app and the tracking services use for the same kind of title
 * ("film" for "movie"; "show", "tv", "tvshow" and "anime" for "series") into one, the same way the
 * watched badges do, so a title counts as watched wherever it is shown.
 */
private fun canonicalType(type: String): String {
    val normalized = type.trim().lowercase()
    return when {
        normalized in watchedItemTypeAliases("movie") -> "movie"
        normalized in watchedItemTypeAliases("series") -> "series"
        else -> normalized
    }
}

private fun isMovieType(type: String): Boolean = canonicalType(type) == "movie"

private fun isSeriesType(type: String): Boolean = canonicalType(type) == "series"

private fun titleKey(type: String, id: String): String = "${canonicalType(type)}:$id"

internal fun spProfileSummary(
    saved: List<LibraryItem>,
    shelves: List<TitleShelf> = emptyList(),
    watched: List<WatchedItem>,
    progress: List<WatchProgressEntry>,
    downloads: List<DownloadItem>,
): SpProfileSummary {
    val fromProgress = progress.map { entry ->
        val image = entry.background ?: entry.poster
        entry.lastUpdatedEpochMs to SpProfileTitle(
            preview = MetaPreview(
                id = entry.parentMetaId,
                type = entry.parentMetaType,
                name = entry.title,
                poster = entry.poster,
                banner = entry.background,
            ),
            imageUrl = image,
        )
    }
    val fromWatched = watched.map { item ->
        item.markedAtEpochMs to SpProfileTitle(
            preview = MetaPreview(id = item.id, type = item.type, name = item.name, poster = item.poster),
            imageUrl = item.poster,
        )
    }
    val activity = (fromProgress + fromWatched)
        .sortedByDescending { it.first }
        .map { it.second }
        .distinctBy { it.key }
        .take(ActivityLimit)

    val favorites = saved
        .sortedByDescending { it.savedAtEpochMs }
        .map { item ->
            SpProfileTitle(
                preview = item.toMetaPreview(),
                imageUrl = item.banner ?: item.landscapePoster ?: item.poster,
            )
        }
        .distinctBy { it.key }

    val startedKeys = HashSet<String>().apply {
        progress.forEach { add(titleKey(it.parentMetaType, it.parentMetaId)) }
        watched.forEach { add(titleKey(it.type, it.id)) }
    }

    val completedProgress = progress.filter { it.isEffectivelyCompleted }
    val watchedMovieKeys = buildSet {
        watched.filter { isMovieType(it.type) }
            .forEach { add("movie:${it.id}") }
        completedProgress.filter { isMovieType(it.parentMetaType) }
            .forEach { add("movie:${it.parentMetaId}") }
    }
    val watchedSeriesKeys = buildSet {
        watched.filter { isSeriesType(it.type) }
            .forEach { add("series:${it.id}") }
        completedProgress.filter { isSeriesType(it.parentMetaType) }
            .forEach { add("series:${it.parentMetaId}") }
    }
    val collectionKeys = (saved + shelves.flatMap { it.items })
        .map { titleKey(it.type, it.id) }
        .toSet()

    val completedDownloads = downloads
        .filter { it.status == DownloadStatus.Completed }
        .sortedByDescending { it.updatedAtEpochMs }

    return SpProfileSummary(
        moviesWatched = watchedMovieKeys.size,
        seriesWatched = watchedSeriesKeys.size,
        collectionCount = collectionKeys.size,
        activity = activity,
        favorites = favorites,
        watchlist = favorites.filterNot { it.key in startedKeys },
        downloads = completedDownloads.map { item ->
            SpProfileTitle(
                preview = MetaPreview(
                    id = item.id,
                    type = item.parentMetaType,
                    name = item.title,
                    poster = item.poster,
                ),
                imageUrl = item.episodeThumbnail ?: item.background ?: item.poster,
            )
        },
    )
}

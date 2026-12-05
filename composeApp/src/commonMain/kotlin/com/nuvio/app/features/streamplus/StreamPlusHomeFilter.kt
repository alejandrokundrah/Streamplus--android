package com.nuvio.app.features.streamplus

import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.MetaPreview

internal enum class SpHomeFilter { Movies, Series, All }

internal fun SpHomeFilter.matches(type: String): Boolean = when (this) {
    SpHomeFilter.Movies -> type.equals("movie", ignoreCase = true)
    SpHomeFilter.Series -> type.equals("series", ignoreCase = true) || type.equals("tv", ignoreCase = true)
    SpHomeFilter.All -> true
}

internal data class SpHomeHighlights(
    val topTen: List<MetaPreview> = emptyList(),
    val topTenKey: String? = null,
    val spotlight: List<MetaPreview> = emptyList(),
    val spotlightSection: HomeCatalogSection? = null,
)

/**
 * Picks the two featured rows from the user's catalogs, in their home screen order:
 * the first matching catalog feeds "Top 10", the next one feeds the wide row.
 */
internal fun spHomeHighlights(
    orderedSections: List<HomeCatalogSection>,
    filter: SpHomeFilter,
): SpHomeHighlights {
    val candidates = orderedSections.mapNotNull { section ->
        val items = section.items.filter { filter.matches(it.type) }.distinctBy { "${it.type}:${it.id}" }
        if (items.isEmpty()) null else section to items
    }
    val first = candidates.getOrNull(0) ?: return SpHomeHighlights()
    val topTen = first.second.take(10)
    val topTenIds = topTen.mapTo(HashSet()) { "${it.type}:${it.id}" }
    val second = candidates.drop(1).firstNotNullOfOrNull { (section, items) ->
        val fresh = items.filterNot { "${it.type}:${it.id}" in topTenIds }.take(12)
        if (fresh.isEmpty()) null else section to fresh
    }
    return SpHomeHighlights(
        topTen = topTen,
        topTenKey = first.first.key,
        spotlight = second?.second.orEmpty(),
        spotlightSection = second?.first,
    )
}

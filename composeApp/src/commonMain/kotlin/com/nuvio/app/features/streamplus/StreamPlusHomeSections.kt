package com.nuvio.app.features.streamplus

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.continueWatchingItemKey
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.sp_continue_watching
import nuvio.composeapp.generated.resources.sp_filter_all
import nuvio.composeapp.generated.resources.sp_filter_movies
import nuvio.composeapp.generated.resources.sp_filter_series
import nuvio.composeapp.generated.resources.sp_remove
import nuvio.composeapp.generated.resources.sp_search
import nuvio.composeapp.generated.resources.sp_see_all
import nuvio.composeapp.generated.resources.sp_show_less
import nuvio.composeapp.generated.resources.sp_top_10
import nuvio.composeapp.generated.resources.sp_top_searches
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val SpHomeFilter.labelRes: StringResource
    get() = when (this) {
        SpHomeFilter.Movies -> Res.string.sp_filter_movies
        SpHomeFilter.Series -> Res.string.sp_filter_series
        SpHomeFilter.All -> Res.string.sp_filter_all
    }

@Composable
internal fun SpHomeHeader(
    filter: SpHomeFilter,
    onFilterSelected: (SpHomeFilter) -> Unit,
    onSearchClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { menuOpen = true }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpText(
                    text = stringResource(filter.labelRes),
                    size = 29.sp,
                    weight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = SpColors.TextPrimary,
                    modifier = Modifier.padding(start = 6.dp).size(26.dp),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = SpColors.SurfaceRaised,
            ) {
                SpHomeFilter.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { SpText(stringResource(option.labelRes), 17.sp, weight = FontWeight.SemiBold) },
                        onClick = {
                            menuOpen = false
                            onFilterSelected(option)
                        },
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .width(108.dp)
                .height(52.dp)
                .clip(CircleShape)
                .background(SpColors.SurfaceRaised)
                .clickable(onClick = onSearchClick)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = SpColors.TextPrimary, modifier = Modifier.size(26.dp))
            SpText(
                text = stringResource(Res.string.sp_search),
                size = 16.sp,
                color = SpColors.TextMuted,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        SpNotificationButton(onNotificationsClick)
    }
}

private val SpPosterShape = RoundedCornerShape(24.dp)

@Composable
private fun SpPosterImage(
    imageUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(SpColors.Placeholder), contentAlignment = Alignment.Center) {
        if (imageUrl.isNullOrBlank()) {
            SpText(title, 15.sp, weight = FontWeight.SemiBold, maxLines = 3, modifier = Modifier.padding(10.dp))
        } else {
            AsyncImage(
                model = imageUrl,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

private val BottomFade = Brush.verticalGradient(
    0.6f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.85f),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpContinueWatchingCard(
    item: ContinueWatchingItem,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(SpPosterShape)
            .combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick),
    ) {
        SpPosterImage(
            imageUrl = item.poster ?: item.background ?: item.imageUrl,
            title = item.title,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(BottomFade))
        val season = item.seasonNumber
        val episode = item.episodeNumber
        if (season != null && episode != null) {
            SpText(
                text = "S$season · E$episode",
                size = 13.sp,
                weight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (item.progressFraction > 0f) 16.dp else 10.dp),
            )
        }
        if (item.progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color.White.copy(alpha = 0.28f)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(item.progressFraction.coerceIn(0.02f, 1f))
                        .background(Color(0xFF4DA3FF)),
                )
            }
        }
        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(width = 32.dp, height = 40.dp)
                    .clip(CircleShape)
                    .background(SpColors.Scrim)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.sp_remove),
                    tint = SpColors.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** A horizontal poster row. "See All" switches to a three column grid of every item. */
@Composable
internal fun SpContinueWatchingSection(
    items: List<ContinueWatchingItem>,
    listState: LazyListState,
    onClick: ((ContinueWatchingItem) -> Unit)?,
    onLongClick: ((ContinueWatchingItem) -> Unit)?,
    onRemove: ((ContinueWatchingItem) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        SpSectionHeader(
            title = stringResource(Res.string.sp_continue_watching),
            actionLabel = stringResource(if (expanded) Res.string.sp_show_less else Res.string.sp_see_all),
            onActionClick = { expanded = !expanded },
        )
        val card: @Composable (ContinueWatchingItem, Modifier) -> Unit = { item, cardModifier ->
            SpContinueWatchingCard(
                item = item,
                onClick = onClick?.let { action -> { action(item) } },
                onLongClick = onLongClick?.let { action -> { action(item) } },
                onRemove = onRemove?.let { action -> { action(item) } },
                modifier = cardModifier,
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { item ->
                            card(item, Modifier.weight(1f).height(170.dp))
                        }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.padding(top = 16.dp),
                state = listState,
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                items(items, key = ::continueWatchingItemKey) { item ->
                    card(item, Modifier.width(112.dp).height(172.dp))
                }
            }
        }
    }
}

/** Large outlined rank number that sits behind the left edge of a poster. */
@Composable
private fun SpRankNumber(rank: Int, modifier: Modifier = Modifier) {
    val strokeWidth = with(LocalDensity.current) { 3.dp.toPx() }
    Text(
        text = rank.toString(),
        style = spTextStyle(130.sp, FontWeight.Bold, Color(0xFFD9D9D9)).copy(
            drawStyle = Stroke(width = strokeWidth),
            letterSpacing = (-8).sp,
        ),
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SpTopTenSection(
    items: List<MetaPreview>,
    onClick: ((MetaPreview) -> Unit)?,
    onLongClick: ((MetaPreview) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SpSectionHeader(title = stringResource(Res.string.sp_top_10))
        LazyRow(
            modifier = Modifier.padding(top = 16.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(items, key = { _, item -> "${item.type}:${item.id}" }) { index, item ->
                val rank = index + 1
                val numberSpace: Dp = if (rank >= 10) 74.dp else 34.dp
                Box(modifier = Modifier.width(numberSpace + 122.dp).height(176.dp)) {
                    SpRankNumber(rank, Modifier.align(Alignment.BottomStart))
                    SpPosterImage(
                        imageUrl = item.poster,
                        title = item.name,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(122.dp)
                            .height(176.dp)
                            .clip(SpPosterShape)
                            .combinedClickable(
                                onClick = { onClick?.invoke(item) },
                                onLongClick = onLongClick?.let { action -> { action(item) } },
                            ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SpSpotlightSection(
    items: List<MetaPreview>,
    onSeeAll: (() -> Unit)?,
    onClick: ((MetaPreview) -> Unit)?,
    onLongClick: ((MetaPreview) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SpSectionHeader(title = stringResource(Res.string.sp_top_searches), onActionClick = onSeeAll)
        LazyRow(
            modifier = Modifier.padding(top = 16.dp),
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            items(items, key = { "${it.type}:${it.id}" }) { item ->
                SpPosterImage(
                    imageUrl = item.landscapePoster ?: item.banner ?: item.poster,
                    title = item.name,
                    modifier = Modifier
                        .width(296.dp)
                        .height(168.dp)
                        .clip(SpPosterShape)
                        .combinedClickable(
                            onClick = { onClick?.invoke(item) },
                            onLongClick = onLongClick?.let { action -> { action(item) } },
                        ),
                )
            }
        }
    }
}

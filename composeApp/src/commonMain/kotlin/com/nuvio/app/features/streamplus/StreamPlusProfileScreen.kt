package com.nuvio.app.features.streamplus

import androidx.compose.material.icons.rounded.Download
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Theaters
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.NuvioScreen
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.profiles.AvatarRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private enum class ProfileListTab(val label: StringResource, val emptyLabel: StringResource) {
    Activity(Res.string.sp_tab_activity, Res.string.sp_empty_activity),
    Favorites(Res.string.sp_tab_favorites, Res.string.sp_empty_favorites),
    Watchlist(Res.string.sp_tab_watchlist, Res.string.sp_empty_watchlist),
    Downloads(Res.string.sp_tab_downloads, Res.string.sp_empty_downloads),
}

@Composable
internal fun StreamPlusProfileScreen(
    listState: LazyListState,
    onSettingsClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onSwitchProfile: (() -> Unit)?,
    onDownloadsClick: () -> Unit,
    onTitleClick: ((MetaPreview) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val profileState by ProfileRepository.state.collectAsStateWithLifecycle()
    LaunchedEffect(profileState.activeProfile?.profileIndex) {
        AvatarRepository.refreshAvatars()
        TitleShelfRepository.reload()
    }
    val libraryState by remember {
        LibraryRepository.ensureLoaded()
        LibraryRepository.uiState
    }.collectAsStateWithLifecycle()
    val watchedState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val progressState by remember {
        WatchProgressRepository.ensureLoaded()
        WatchProgressRepository.uiState
    }.collectAsStateWithLifecycle()
    val downloadsState by remember {
        DownloadsRepository.ensureLoaded()
        DownloadsRepository.uiState
    }.collectAsStateWithLifecycle()
    val shelvesState by TitleShelfRepository.state.collectAsStateWithLifecycle()

    val profile = profileState.activeProfile
    val summary = remember(
        libraryState.items,
        shelvesState.profileId,
        shelvesState.shelves,
        watchedState.items,
        progressState.entries,
        downloadsState.items,
    ) {
        spProfileSummary(
            saved = libraryState.items,
            shelves = shelvesState.shelves.takeIf { shelvesState.profileId == ProfileRepository.activeProfileId }.orEmpty(),
            watched = watchedState.items,
            progress = progressState.entries,
            downloads = downloadsState.items,
        )
    }
    var selectedTabName by rememberSaveable(profile?.profileIndex) { mutableStateOf(ProfileListTab.Activity.name) }
    val selectedTab = ProfileListTab.valueOf(selectedTabName)
    val titles = when (selectedTab) {
        ProfileListTab.Activity -> summary.activity
        ProfileListTab.Favorites -> summary.favorites
        ProfileListTab.Watchlist -> summary.watchlist
        ProfileListTab.Downloads -> summary.downloads
    }

    NuvioScreen(
        modifier = modifier,
        horizontalPadding = 0.dp,
        listState = listState,
        containerColor = SpColors.Background,
    ) {
        item(key = "sp_profile_header") {
            val name = profile?.name.orEmpty()
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.matchParentSize().background(
                        Brush.radialGradient(0f to Color(0x59285C99), 1f to Color.Transparent),
                    ),
                )
                Icon(
                    imageVector = Icons.Outlined.Theaters,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.06f),
                    modifier = Modifier.align(Alignment.TopStart).offset(x = (-44).dp, y = 36.dp).size(170.dp).rotate(-14f),
                )
                Icon(
                    imageVector = Icons.Outlined.Movie,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.06f),
                    modifier = Modifier.align(Alignment.CenterEnd).offset(x = 44.dp).size(160.dp).rotate(10f),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SpTopBar(
                        title = stringResource(Res.string.sp_profile_title),
                        leadingIcon = Icons.Outlined.Settings,
                        leadingDescription = stringResource(Res.string.sp_settings),
                        onLeadingClick = onSettingsClick,
                        onNotificationsClick = onNotificationsClick,
                    )
                    if (profile != null) {
                        Box(
                            modifier = Modifier
                                .padding(top = 18.dp)
                                .size(158.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, Color(0xFF3B6F9E), CircleShape)
                                .clickable(enabled = onSwitchProfile != null) { onSwitchProfile?.invoke() },
                            contentAlignment = Alignment.Center,
                        ) {
                            SpProfileAvatar(profile = profile, size = 142.dp)
                        }
                        SpText(
                            text = name.ifBlank { stringResource(Res.string.profile_label_number, profile.profileIndex) },
                            size = 36.sp,
                            weight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 22.dp, start = 20.dp, end = 20.dp),
                        )
                        val handle = name.lowercase().filter { it.isLetterOrDigit() }
                        if (handle.isNotEmpty()) {
                            SpText("@$handle", 22.sp, color = SpColors.TextMuted)
                        }
                        Row(
                            modifier = Modifier
                                .padding(top = 16.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(SpColors.Surface)
                                .clickable { onDownloadsClick() }
                                .padding(horizontal = 22.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = SpColors.TextPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                            SpText(
                                text = stringResource(Res.string.compose_settings_root_downloads_title),
                                size = 17.sp,
                                weight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
        item(key = "sp_profile_stats") {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Stat(summary.moviesWatched, stringResource(Res.string.sp_stat_movies), Modifier.weight(1f))
                StatDivider()
                Stat(summary.seriesWatched, stringResource(Res.string.sp_stat_series), Modifier.weight(1f))
                StatDivider()
                Stat(summary.collectionCount, stringResource(Res.string.sp_stat_collection), Modifier.weight(1f))
                StatDivider()
                Stat(summary.downloads.size, stringResource(Res.string.sp_stat_downloads), Modifier.weight(1f))
            }
        }
        item(key = "sp_profile_tabs") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(30.dp),
            ) {
                ProfileListTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .clickable { selectedTabName = tab.name },
                    ) {
                        SpText(
                            text = stringResource(tab.label),
                            size = 20.sp,
                            weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) SpColors.TextPrimary else SpColors.TextMuted,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(if (selected) SpColors.TextPrimary else Color.Transparent),
                        )
                    }
                }
            }
        }
        if (titles.isEmpty()) {
            item(key = "sp_profile_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SpText(
                        text = stringResource(selectedTab.emptyLabel),
                        size = 17.sp,
                        color = SpColors.TextMuted,
                        maxLines = 3,
                    )
                    if (selectedTab == ProfileListTab.Downloads) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SpColors.TextPrimary)
                                .clickable(onClick = onDownloadsClick)
                                .padding(horizontal = 22.dp, vertical = 12.dp),
                        ) {
                            SpText(
                                text = stringResource(Res.string.downloads_show_downloads),
                                size = 16.sp,
                                weight = FontWeight.SemiBold,
                                color = SpColors.Background,
                            )
                        }
                    }
                }
            }
        } else {
            items(titles.chunked(2), key = { row -> "sp_row_${selectedTab.name}_${row.first().key}" }) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    row.forEach { title ->
                        ActivityCard(
                            title = title,
                            onClick = {
                                if (selectedTab == ProfileListTab.Downloads) {
                                    onDownloadsClick()
                                } else {
                                    onTitleClick?.invoke(title.preview)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Stat(value: Int, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        SpText(value.toString(), 28.sp, weight = FontWeight.Bold)
        androidx.compose.material3.Text(
            text = label,
            style = spTextStyle(15.sp, color = SpColors.TextMuted),
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
private fun StatDivider() {
    Box(Modifier.width(1.dp).fillMaxHeight().background(SpColors.Divider))
}

@Composable
private fun ActivityCard(title: SpProfileTitle, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .height(184.dp)
            .clip(shape)
            .background(SpColors.Placeholder)
            .border(1.dp, SpColors.Divider, shape)
            .clickable(onClick = onClick),
    ) {
        if (title.imageUrl != null) {
            AsyncImage(
                model = title.imageUrl,
                contentDescription = title.preview.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            SpText(
                text = title.preview.name,
                size = 16.sp,
                weight = FontWeight.SemiBold,
                maxLines = 3,
                modifier = Modifier.align(Alignment.Center).padding(12.dp),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
                .size(52.dp)
                .clip(CircleShape)
                .background(SpColors.Scrim),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = stringResource(Res.string.sp_play),
                tint = SpColors.TextPrimary,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

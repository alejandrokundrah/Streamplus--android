package com.nuvio.app.features.streamplus

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.NuvioScreen
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.library.LibrarySourceMode
import com.nuvio.app.features.library.toMetaPreview
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StreamPlusCollectionScreen(
    listState: LazyListState,
    onBack: () -> Unit,
    onNotificationsClick: () -> Unit,
    onFullLibraryClick: () -> Unit,
    onTitleClick: ((MetaPreview) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val profileState by ProfileRepository.state.collectAsStateWithLifecycle()
    val activeProfileId = profileState.activeProfile?.profileIndex
    LaunchedEffect(activeProfileId) { TitleShelfRepository.reload() }
    val shelvesState by TitleShelfRepository.state.collectAsStateWithLifecycle()
    // Never show another profile's shelves while the reload is pending.
    val shelves = shelvesState.shelves.takeIf { shelvesState.profileId == ProfileRepository.activeProfileId }.orEmpty()

    val libraryState by remember {
        LibraryRepository.ensureLoaded()
        LibraryRepository.uiState
    }.collectAsStateWithLifecycle()
    val savedItems = remember(libraryState.items, shelves) {
        // A title can belong to a custom collection without being in the
        // global watchlist. Keep those titles visible on the default view too.
        (libraryState.items + shelves.flatMap { it.items })
            .distinctBy(::shelfItemKey)
            .sortedByDescending { it.savedAtEpochMs }
    }

    var selectedShelfId by rememberSaveable(activeProfileId) { mutableStateOf<String?>(null) }
    val selectedShelf = shelves.firstOrNull { it.id == selectedShelfId }
    val shownItems = selectedShelf?.items?.distinctBy(::shelfItemKey) ?: savedItems
    // Tracking service libraries are managed from the full library screen.
    val canRemove = selectedShelf != null || libraryState.sourceMode == LibrarySourceMode.LOCAL

    var showNewShelfDialog by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var shelfToDelete by remember { mutableStateOf<TitleShelf?>(null) }
    var itemToRemove by remember { mutableStateOf<LibraryItem?>(null) }

    NuvioScreen(
        modifier = modifier,
        horizontalPadding = 0.dp,
        listState = listState,
        containerColor = SpColors.Background,
    ) {
        item(key = "sp_collection_top") {
            SpTopBar(
                title = stringResource(Res.string.sp_collection_title),
                leadingIcon = Icons.Rounded.ArrowBackIosNew,
                leadingDescription = stringResource(Res.string.sp_back),
                onLeadingClick = onBack,
                onNotificationsClick = onNotificationsClick,
            )
        }
        item(key = "sp_collection_shelves") {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                SpSectionHeader(title = stringResource(Res.string.sp_my_collections))
                LazyRow(
                    modifier = Modifier.padding(top = 16.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "new") {
                        SpAddCard(
                            label = stringResource(Res.string.sp_new_collection),
                            onClick = { showNewShelfDialog = true },
                            cornerRadius = 30.dp,
                            modifier = Modifier.width(156.dp).height(216.dp),
                        )
                    }
                    items(shelves, key = { it.id }) { shelf ->
                        ShelfCard(
                            shelf = shelf,
                            isSelected = shelf.id == selectedShelf?.id,
                            // Tapping the selected shelf again goes back to all saved titles.
                            onClick = { selectedShelfId = shelf.id.takeUnless { it == selectedShelf?.id } },
                        )
                    }
                }
            }
        }
        item(key = "sp_collection_list_header") {
            Column(modifier = Modifier.padding(top = 14.dp)) {
                SpSectionHeader(
                    title = selectedShelf?.name ?: stringResource(Res.string.sp_saved_titles),
                    actionLabel = stringResource(Res.string.sp_full_library),
                    onActionClick = onFullLibraryClick,
                )
                if (selectedShelf != null) {
                    Row(
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PillButton(Icons.Rounded.Add, stringResource(Res.string.sp_add_titles)) { showPicker = true }
                        PillButton(Icons.Outlined.Delete, stringResource(Res.string.sp_delete_collection)) {
                            shelfToDelete = selectedShelf
                        }
                    }
                }
            }
        }
        if (shownItems.isEmpty()) {
            item(key = "sp_collection_empty") {
                SpText(
                    text = stringResource(
                        if (selectedShelf == null) Res.string.sp_empty_saved else Res.string.sp_empty_collection,
                    ),
                    size = 17.sp,
                    color = SpColors.TextMuted,
                    maxLines = 3,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                )
            }
        } else {
            items(shownItems, key = { "sp_title_${shelfItemKey(it)}" }) { item ->
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    FeaturedCard(
                        item = item,
                        onClick = { onTitleClick?.invoke(item.toMetaPreview()) },
                        onRemove = if (canRemove) {
                            { itemToRemove = item }
                        } else {
                            null
                        },
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showNewShelfDialog) {
        NewShelfDialog(
            onDismiss = { showNewShelfDialog = false },
            onCreate = { name ->
                showNewShelfDialog = false
                TitleShelfRepository.create(name)?.let { selectedShelfId = it }
            },
        )
    }

    if (showPicker && selectedShelf != null) {
        TitlePickerDialog(
            shelf = selectedShelf,
            savedItems = savedItems,
            onToggle = { TitleShelfRepository.toggle(selectedShelf.id, it) },
            onDismiss = { showPicker = false },
        )
    }

    shelfToDelete?.let { shelf ->
        ConfirmDialog(
            message = stringResource(Res.string.sp_delete_collection_message, shelf.name),
            confirmLabel = stringResource(Res.string.sp_delete),
            onConfirm = {
                shelfToDelete = null
                TitleShelfRepository.delete(shelf.id)
            },
            onDismiss = { shelfToDelete = null },
        )
    }

    itemToRemove?.let { item ->
        ConfirmDialog(
            message = stringResource(Res.string.sp_remove_title_message, item.name),
            confirmLabel = stringResource(Res.string.sp_remove),
            onConfirm = {
                itemToRemove = null
                val shelf = selectedShelf
                if (shelf != null) {
                    TitleShelfRepository.toggle(shelf.id, item)
                } else if (LibraryRepository.isSaved(item.id, item.type)) {
                    LibraryRepository.toggleLocalSaved(item)
                }
            },
            onDismiss = { itemToRemove = null },
        )
    }
}

@Composable
private fun ShelfCard(shelf: TitleShelf, isSelected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        modifier = Modifier
            .width(156.dp)
            .height(216.dp)
            .clip(shape)
            .background(SpColors.Surface)
            .then(if (isSelected) Modifier.border(2.dp, SpColors.TextPrimary, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(24.dp)),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (row in 0..1) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (column in 0..1) {
                        val poster = shelf.items.getOrNull(row * 2 + column)?.poster
                        Box(Modifier.weight(1f).fillMaxSize().background(SpColors.Placeholder)) {
                            if (poster != null) {
                                AsyncImage(
                                    model = poster,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                    }
                }
            }
        }
        SpText(
            text = shelf.name,
            size = 18.sp,
            weight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp),
        )
        SpText(
            text = if (shelf.items.size == 1) {
                stringResource(Res.string.sp_title_count_one)
            } else {
                stringResource(Res.string.sp_title_count, shelf.items.size)
            },
            size = 14.sp,
            color = SpColors.TextMuted,
            modifier = Modifier.padding(start = 8.dp, top = 2.dp),
        )
    }
}

@Composable
private fun PillButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(SpColors.SurfaceRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = SpColors.TextPrimary, modifier = Modifier.size(18.dp))
        SpText(label, 15.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun FeaturedCard(
    item: LibraryItem,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val linkCopied = stringResource(Res.string.sp_link_copied)
    val imdbId = item.imdbId ?: item.id.takeIf { it.startsWith("tt") }?.substringBefore(':')
    Box(
        modifier = modifier
            .height(370.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(SpColors.Surface)
            .clickable(onClick = onClick),
    ) {
        (item.banner ?: item.landscapePoster ?: item.poster)?.let { image ->
            AsyncImage(
                model = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f)),
            ),
        )
        if (onRemove != null) {
            SpCircleButton(
                icon = Icons.Outlined.Delete,
                contentDescription = stringResource(Res.string.sp_remove),
                onClick = onRemove,
                modifier = Modifier.align(Alignment.TopEnd).padding(18.dp),
                size = 44.dp,
                iconSize = 22.dp,
                background = SpColors.Scrim,
            )
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            androidx.compose.material3.Text(
                text = item.name.uppercase(),
                style = spTextStyle(32.sp, FontWeight.Bold),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xE6FFFFFF)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(Res.string.sp_play),
                        tint = SpColors.Background,
                        modifier = Modifier.size(26.dp),
                    )
                }
                val details = listOfNotNull(item.genres.firstOrNull(), item.releaseInfo?.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
                if (details.isNotEmpty()) {
                    SpText(details, 18.sp, modifier = Modifier.padding(start = 14.dp))
                }
            }
            Row(
                modifier = Modifier.padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item.imdbRating?.takeIf { it.isNotBlank() }?.let { rating ->
                    FooterAction(Icons.Outlined.StarOutline, rating)
                }
                if (imdbId != null) {
                    FooterAction(Icons.Outlined.Share, stringResource(Res.string.sp_share)) {
                        clipboard.setText(AnnotatedString("${item.name} https://www.imdb.com/title/$imdbId/"))
                        NuvioToastController.show(linkCopied)
                    }
                }
            }
        }
    }
}

@Composable
private fun FooterAction(icon: ImageVector, label: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = if (onClick != null) Modifier.clip(CircleShape).clickable(onClick = onClick).padding(4.dp) else Modifier.padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = SpColors.TextPrimary, modifier = Modifier.size(26.dp))
        SpText(label, 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun DialogButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled) {
        SpText(label, 16.sp, weight = FontWeight.SemiBold, color = if (enabled) SpColors.TextPrimary else SpColors.TextMuted)
    }
}

@Composable
private fun ConfirmDialog(message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SpColors.SurfaceRaised,
        text = { SpText(message, 17.sp, maxLines = 6) },
        confirmButton = { DialogButton(confirmLabel, onConfirm) },
        dismissButton = { DialogButton(stringResource(Res.string.sp_cancel), onDismiss) },
    )
}

@Composable
private fun NewShelfDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SpColors.SurfaceRaised,
        title = { SpText(stringResource(Res.string.sp_new_collection), 22.sp, weight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                singleLine = true,
                textStyle = spTextStyle(17.sp),
                placeholder = { SpText(stringResource(Res.string.sp_collection_name), 17.sp, color = SpColors.TextMuted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SpColors.TextPrimary,
                    unfocusedBorderColor = SpColors.Dashed,
                    cursorColor = SpColors.TextPrimary,
                ),
            )
        },
        confirmButton = {
            DialogButton(stringResource(Res.string.sp_create), { onCreate(name) }, enabled = name.isNotBlank())
        },
        dismissButton = { DialogButton(stringResource(Res.string.sp_cancel), onDismiss) },
    )
}

/** Lets the user tick saved and watched titles into a shelf. */
@Composable
private fun TitlePickerDialog(
    shelf: TitleShelf,
    savedItems: List<LibraryItem>,
    onToggle: (LibraryItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val watchedState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val progressState by remember {
        WatchProgressRepository.ensureLoaded()
        WatchProgressRepository.uiState
    }.collectAsStateWithLifecycle()
    val candidates = remember(savedItems, watchedState.items, progressState.entries) {
        val inProgress = progressState.entries.sortedByDescending { it.lastUpdatedEpochMs }.map { entry ->
            LibraryItem(
                id = entry.parentMetaId,
                type = entry.parentMetaType,
                name = entry.title,
                poster = entry.poster,
                banner = entry.background,
                savedAtEpochMs = entry.lastUpdatedEpochMs,
            )
        }
        val watched = watchedState.items.sortedByDescending { it.markedAtEpochMs }.map { watchedItem ->
            LibraryItem(
                id = watchedItem.id,
                type = watchedItem.type,
                name = watchedItem.name,
                poster = watchedItem.poster,
                releaseInfo = watchedItem.releaseInfo,
                savedAtEpochMs = watchedItem.markedAtEpochMs,
            )
        }
        (savedItems + inProgress + watched).filter { it.name.isNotBlank() }.distinctBy(::shelfItemKey)
    }
    val chosen = shelf.items.mapTo(HashSet(), ::shelfItemKey)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SpColors.SurfaceRaised,
        title = { SpText(stringResource(Res.string.sp_add_titles), 22.sp, weight = FontWeight.Bold) },
        text = {
            if (candidates.isEmpty()) {
                SpText(stringResource(Res.string.sp_add_titles_empty), 16.sp, color = SpColors.TextMuted, maxLines = 4)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(candidates, key = ::shelfItemKey) { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onToggle(item) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = item.poster,
                                contentDescription = null,
                                modifier = Modifier.width(40.dp).height(58.dp)
                                    .clip(RoundedCornerShape(8.dp)).background(SpColors.Placeholder),
                                contentScale = ContentScale.Crop,
                            )
                            SpText(
                                text = item.name,
                                size = 16.sp,
                                maxLines = 2,
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            )
                            if (shelfItemKey(item) in chosen) {
                                Icon(Icons.Rounded.Check, stringResource(Res.string.sp_selected), tint = SpColors.TextPrimary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { DialogButton(stringResource(Res.string.sp_done), onDismiss) },
    )
}

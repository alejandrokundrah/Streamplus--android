package com.nuvio.app.features.streamplus

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.ScreenActivityEffect
import kotlinx.coroutines.flow.Flow

/**
 * Shows the Stream+ page of a tab, or the older full screen it links to (Settings, Library).
 * [requestOpen] forces the older screen, for deep links into it.
 */
@Composable
internal fun SpTabWithDetail(
    stateKey: Any?,
    requestOpen: Boolean,
    reselectRequests: Flow<Unit>,
    page: @Composable (listState: androidx.compose.foundation.lazy.LazyListState, openDetail: () -> Unit) -> Unit,
    detail: @Composable (closeDetail: () -> Unit) -> Unit,
) {
    var detailOpen by rememberSaveable(stateKey) { mutableStateOf(false) }
    if (requestOpen && !detailOpen) detailOpen = true
    val listState = rememberLazyListState()

    if (detailOpen) {
        // Registered before the detail content, so back handlers inside it take priority.
        PlatformBackHandler(enabled = LocalScreenActive.current, onBack = { detailOpen = false })
        detail { detailOpen = false }
    } else {
        ScreenActivityEffect(reselectRequests, listState) { active ->
            if (!active) return@ScreenActivityEffect
            reselectRequests.collect { listState.animateScrollToItem(0) }
        }
        page(listState) { detailOpen = true }
    }
}

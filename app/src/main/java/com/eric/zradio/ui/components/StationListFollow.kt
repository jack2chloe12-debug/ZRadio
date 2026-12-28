package com.eric.zradio.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.eric.zradio.ZRadioApp
import com.eric.zradio.model.StationTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Classic two-stage scroll plan for virtualized lists (CarPlay / Spotify automotive pattern):
 * place the active station at [anchorSlot] (default row 2) so consecutive steering-wheel steps feel
 * like turning a tuned dial. For far jumps, snap near the target first then animate the final rows,
 * avoiding LazyList's long-distance animateScrollToItem stall/cancellation pitfalls.
 */
data class ListScrollPlan(
    val snapToIndex: Int?,
    val animateToIndex: Int
)

internal fun computeListScrollPlan(
    playingIndex: Int,
    totalCount: Int,
    firstVisibleIndex: Int,
    anchorSlot: Int = 1
): ListScrollPlan? {
    if (totalCount <= 0 || playingIndex !in 0 until totalCount) return null
    val maxTop = (totalCount - 1).coerceAtLeast(0)
    val targetTop = (playingIndex - anchorSlot).coerceIn(0, maxTop)

    // Already resting at the desired anchor position: no redundant motion.
    if (targetTop == firstVisibleIndex) return null

    val snapTo = if (abs(targetTop - firstVisibleIndex) > 10) {
        (playingIndex - 4).coerceAtLeast(0)
    } else {
        null
    }
    return ListScrollPlan(snapToIndex = snapTo, animateToIndex = targetTop)
}

/**
 * Decides whether an external channel skip (steering wheel / media key / transport button) that
 * landed outside displayedIds should realign the directory Tab. User filtering does not change
 * playingId, and this effect is only invoked on sequential skip events, never on manual browsing.
 */
internal fun resolveListTabForExternalSkip(
    playingId: Int?,
    visibleIds: List<Int>,
    selectedTab: StationTab,
    cycleFavoritesOnly: Boolean,
    favoriteIds: List<Int>
): StationTab? {
    if (playingId == null || visibleIds.contains(playingId)) return null
    if (cycleFavoritesOnly && favoriteIds.contains(playingId)) {
        return if (selectedTab != StationTab.FAVORITES) StationTab.FAVORITES else null
    }
    if (visibleIds.isEmpty()) {
        return if (selectedTab != StationTab.ALL) StationTab.ALL else null
    }
    return null
}

/**
 * Follow must pause ONLY during explicit reorder mode or an active finger drag.
 * Note: canDragReorder in PhoneLayout is true whenever favorites > 1 (long-press gesture enabled),
 * which must NOT suppress steering-wheel auto-scrolling during normal favorites browsing.
 */
internal fun shouldSuppressStationFollow(reorderModeEnabled: Boolean, draggingId: Int?): Boolean {
    return reorderModeEnabled || draggingId != null
}

/**
 * Shared steering-wheel / sequential skip auto-scroll follower for BOTH CarLayout and PhoneLayout
 * (car head-units with "car mode = OFF" render PhoneLayout).
 */
@Composable
internal fun StationSequentialSkipFollowEffect(
    listState: LazyListState,
    displayedIds: List<Int>,
    playingId: Int?,
    selectedTab: StationTab,
    cycleFavoritesOnly: Boolean,
    favoriteIds: List<Int>,
    isReorderMode: Boolean,
    searchQuery: String,
    onSelectTab: (StationTab) -> Unit,
    onClearSearch: () -> Unit
) {
    val context = LocalContext.current
    val skipFlow = remember(context) {
        (context.applicationContext as? ZRadioApp)?.engine?.sequentialSkipFlow
    } ?: return

    val idsState = rememberUpdatedState(displayedIds)
    val playingState = rememberUpdatedState(playingId)
    val tabState = rememberUpdatedState(selectedTab)
    val favOnlyState = rememberUpdatedState(cycleFavoritesOnly)
    val favIdsState = rememberUpdatedState(favoriteIds)
    val reorderState = rememberUpdatedState(isReorderMode)
    val queryState = rememberUpdatedState(searchQuery)
    val selectTabState = rememberUpdatedState(onSelectTab)
    val clearSearchState = rememberUpdatedState(onClearSearch)

    LaunchedEffect(listState, skipFlow) {
        skipFlow.collectLatest { targetStationId ->
            // Tiny coalescing window so rapid multi-press on steering wheel settles on the final target.
            delay(35L)
            if (reorderState.value) return@collectLatest
            // Use the exact target station emitted by RadioEngine.next/prevStation() — never lag behind
            // waiting for async line-probing snapshot updates. Fallback to current playingId if needed.
            val pid = targetStationId.takeIf { it > 0 } ?: playingState.value ?: return@collectLatest

            var ids = idsState.value
            val targetTab = resolveListTabForExternalSkip(
                playingId = pid,
                visibleIds = ids,
                selectedTab = tabState.value,
                cycleFavoritesOnly = favOnlyState.value,
                favoriteIds = favIdsState.value
            )
            if (targetTab != null) {
                selectTabState.value(targetTab)
                if (targetTab == StationTab.ALL && queryState.value.isNotEmpty()) {
                    clearSearchState.value()
                }
                // Suspend until the new tab's list actually emits and contains the playing station.
                withTimeoutOrNull(1500L) {
                    snapshotFlow { idsState.value }.first { it.contains(pid) }
                }
                ids = idsState.value
            }

            yield() // let state updates settle before computing the target slot
            ids = idsState.value
            val idx = ids.indexOf(pid)
            if (idx < 0) return@collectLatest
            val plan = computeListScrollPlan(idx, ids.size, listState.firstVisibleItemIndex) ?: return@collectLatest

            if (plan.snapToIndex != null) {
                listState.scrollToItem(plan.snapToIndex)
                yield()
            }
            listState.animateScrollToItem(plan.animateToIndex)
        }
    }
}

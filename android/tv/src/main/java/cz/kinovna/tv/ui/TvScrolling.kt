package cz.kinovna.tv.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Offset that always aligns the focused element to the top edge (minus [space] for the row title). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberPinToTopSpec(space: Dp): BringIntoViewSpec {
    val spacePx = with(LocalDensity.current) { space.toPx() }
    return remember(spacePx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - spacePx
        }
    }
}

/**
 * Grid (Library, List): the row with focus is always aligned to the top (filters and title are outside
 * the grid), so no cut-off row stays above it. The offset is recomputed at every animation step,
 * so the rule must not depend on whether the element is currently visible (the animation would stop halfway).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvPinnedScroll(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPinToTopSpec(GRID_TOP_GAP), content = content)
}

/** Space above the row aligned to the top (the enlarged card with focus is not clipped). */
private val GRID_TOP_GAP = 16.dp

/**
 * Vertical list of sections (title detail): the section with focus is aligned to the top as a whole, the first section
 * all the way to the top (with the title). Below the last section there is space so that it too can be aligned to the top
 * and nothing cut off stays above it. Horizontal rows inside sections scroll as usual.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSectionColumn(
    sections: List<Pair<Any, @Composable () -> Unit>>,
    contentPadding: PaddingValues,
    spacing: Dp,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val inner = LocalBringIntoViewSpec.current
    // Vertical scrolling is driven by the sections themselves (scrollToItem), automatic scrolling to the focus is off.
    val none = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val top = contentPadding.calculateTopPadding()
    // A section below the first is aligned to the top edge (just a small gap), not below the top edge of the list:
    // otherwise the end of the previous section would show through in the margin.
    val pinOffset = with(density) { (top - SECTION_TOP_GAP).coerceAtLeast(0.dp).roundToPx() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val bottom = maxHeight * 0.7f
        CompositionLocalProvider(LocalBringIntoViewSpec provides none) {
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(
                    start = contentPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                    end = contentPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                    top = top,
                    bottom = bottom,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(sections, key = { _, section -> section.first }) { index, (_, content) ->
                    Box(
                        Modifier.onFocusChanged { focus ->
                            if (focus.hasFocus) scope.launch {
                                // Does the section fit entirely below the start of the page? Then nothing scrolls (the title is visible too).
                                val info = state.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                                val fitsAtTop = state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 &&
                                    item != null && item.offset + item.size <= info.viewportEndOffset
                                when {
                                    index == 0 -> state.animateScrollToItem(0)
                                    !fitsAtTop -> state.animateScrollToItem(index, pinOffset)
                                }
                            }
                        },
                    ) {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides inner) { content() }
                    }
                }
            }
        }
    }
}

/** Gap above a section aligned to the top. */
private val SECTION_TOP_GAP = 24.dp

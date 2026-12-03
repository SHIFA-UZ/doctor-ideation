package shifa.doctor.ui.widgets

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember

/** How often the current tab was tapped again at its root (the shell's `rootTaps`, flow 01/16 §7). */
val LocalRootReselect = compositionLocalOf { 0 }

/** Runs [toTop] on each re-tap of the tab this screen is the root of; not when the screen opens. */
@Composable
fun ScrollToTopOnReselect(toTop: suspend () -> Unit) {
    val taps = LocalRootReselect.current
    val opened = remember { taps }
    LaunchedEffect(taps) { if (taps != opened) toTop() }
}

/** A tab root's scroll: back to the top when its tab is tapped again. */
@Composable
fun rememberRootScrollState(): ScrollState {
    val scroll = rememberScrollState()
    ScrollToTopOnReselect { scroll.animateScrollTo(0) }
    return scroll
}

/** A tab root's list: back to the first item when its tab is tapped again. */
@Composable
fun rememberRootListState(): LazyListState {
    val list = rememberLazyListState()
    ScrollToTopOnReselect { list.animateScrollToItem(0) }
    return list
}

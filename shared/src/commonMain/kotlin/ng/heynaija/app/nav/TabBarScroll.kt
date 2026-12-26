package ng.heynaija.app.nav

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Listens to every page's scrolling, so the tab bar can make room while the member
 * reads down ([minimised]) and come back when they swipe back or reach the top. A
 * move counts once it adds up to [thresholdPx] one way, so a twitch does nothing.
 *
 * A page that sends its list back to the top by itself, or shows another list in
 * place, is not heard here: it says so with [WholeTabBarAtTop] or [WholeTabBarOn].
 */
class TabBarScroll(private val thresholdPx: Float) : NestedScrollConnection {
    var minimised by mutableStateOf(false)
        private set
    private var moved = 0f

    /** After [expand], what still glides from an earlier swipe does not count: only a new one does. */
    private var waiting = false

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y > 0f) {
            expand()
        } else if (consumed.y != 0f) {
            if (source == NestedScrollSource.UserInput) waiting = false
            if (waiting) return Offset.Zero
            if (consumed.y * moved < 0f) moved = 0f
            moved += consumed.y
            if (moved <= -thresholdPx) minimised = true
            if (moved >= thresholdPx) minimised = false
        }
        return Offset.Zero
    }

    /** The whole bar again: another page, another tab, the top of a list, or the member asked for it. */
    fun expand() {
        minimised = false
        moved = 0f
        waiting = true
    }
}

val LocalTabBarScroll = staticCompositionLocalOf { TabBarScroll(Float.MAX_VALUE) }

/** The whole tab bar whenever [list] is at its top, for a page that scrolls itself there. */
@Composable
fun WholeTabBarAtTop(list: ScrollableState) {
    val bar = LocalTabBarScroll.current
    LaunchedEffect(bar, list) { snapshotFlow { list.canScrollBackward }.collect { if (!it) bar.expand() } }
}

/** The whole tab bar when [shown] changes: a page that shows another list, or something else, in place. */
@Composable
fun WholeTabBarOn(shown: Any?) {
    val bar = LocalTabBarScroll.current
    LaunchedEffect(bar, shown) { bar.expand() }
}

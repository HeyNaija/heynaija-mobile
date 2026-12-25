package ng.heynaija.app.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Listens to every page's scrolling, so the tab bar can make room while the member
 * reads down ([minimised]) and come back when they swipe back or reach the top. A
 * move counts once it adds up to [thresholdPx] one way, so a twitch does nothing.
 */
class TabBarScroll(private val thresholdPx: Float) : NestedScrollConnection {
    var minimised by mutableStateOf(false)
        private set
    private var moved = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y > 0f) {
            expand()
        } else if (consumed.y != 0f) {
            if (consumed.y * moved < 0f) moved = 0f
            moved += consumed.y
            if (moved <= -thresholdPx) minimised = true
            if (moved >= thresholdPx) minimised = false
        }
        return Offset.Zero
    }

    /** The whole bar again: another page, another tab, or the member asked for it. */
    fun expand() {
        minimised = false
        moved = 0f
    }
}

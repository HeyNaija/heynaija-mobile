package ng.heynaija.app.nav

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabBarScrollTest {
    private val bar = TabBarScroll(thresholdPx = 50f)

    /** Reading down moves the list by a negative y; [left] is what the list had no room to move by. */
    private fun move(y: Float, x: Float = 0f, left: Float = 0f) =
        bar.onPostScroll(Offset(x, y), Offset(0f, left), NestedScrollSource.UserInput)

    /** The list goes on by itself once the finger has left it. */
    private fun glide(y: Float) = bar.onPostScroll(Offset(0f, y), Offset.Zero, NestedScrollSource.SideEffect)

    @Test fun readingDownShrinks() { move(-60f); assertTrue(bar.minimised) }

    @Test fun aTwitchDoesNot() { move(-30f); assertFalse(bar.minimised) }

    @Test fun smallMovesAddUp() { move(-30f); move(-30f); assertTrue(bar.minimised) }

    @Test fun changingDirectionStartsAgain() { move(-30f); move(10f); move(-30f); assertFalse(bar.minimised) }

    @Test fun swipingBackGrows() { move(-60f); move(60f); assertFalse(bar.minimised) }

    @Test fun aSmallSwipeBackDoesNot() { move(-60f); move(20f); assertTrue(bar.minimised) }

    @Test fun sidewaysNeverShrinks() { move(0f, x = -300f); assertFalse(bar.minimised) }

    /** Pulled down with nothing left to scroll. */
    @Test fun theTopGrows() { move(-60f); move(0f, left = 5f); assertFalse(bar.minimised) }

    /** A list too short to scroll moves by nothing. */
    @Test fun aShortListNeverShrinks() { move(0f, left = -300f); assertFalse(bar.minimised) }

    @Test fun glidingShrinksToo() { move(-30f); glide(-30f); assertTrue(bar.minimised) }

    /** The bar's button tapped, or Back pressed, while the list still glides. */
    @Test fun aGlideDoesNotUndoExpand() { move(-60f); bar.expand(); glide(-200f); assertFalse(bar.minimised) }

    @Test fun aNewSwipeCountsAfterExpand() { move(-60f); bar.expand(); glide(-200f); move(-30f); glide(-30f); assertTrue(bar.minimised) }

    @Test fun expandForgetsWhatWasScrolled() { move(-40f); bar.expand(); move(-20f); assertFalse(bar.minimised) }
}

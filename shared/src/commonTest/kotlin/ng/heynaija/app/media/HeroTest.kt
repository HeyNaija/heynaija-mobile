package ng.heynaija.app.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeroTest {
    private val screen = Rect(0f, 0f, 400f, 800f)

    private fun assertNear(expected: Rect, actual: Rect) {
        listOf(expected.left to actual.left, expected.top to actual.top, expected.right to actual.right, expected.bottom to actual.bottom)
            .forEach { (e, a) -> assertEquals(e, a, 0.01f, "expected $expected, was $actual") }
    }

    @Test
    fun aPictureShowsWholeOnTheScreenAndFillsItsTile() {
        // 3:2, on a tall screen: as wide as the screen, in the middle.
        assertNear(Rect(0f, 266.67f, 400f, 533.33f), fitInside(1.5f, screen))
        // A tall one on a wide box: as tall as the box.
        assertNear(Rect(175f, 0f, 225f, 100f), fitInside(0.5f, Rect(0f, 0f, 400f, 100f)))
        // In a square tile, a 3:2 picture is cut at the sides.
        assertNear(Rect(-25f, 0f, 125f, 100f), fillCovering(1.5f, Rect(0f, 0f, 100f, 100f)))
    }

    @Test
    fun itGrowsFromThePostAndEndsWholeOnTheScreen() {
        val tile = Rect(20f, 300f, 120f, 400f)
        val full = fitInside(1.5f, screen)
        val start = heroFrame(tile, crop = true, aspect = 1.5f, to = full, progress = 0f, corner = 8f)
        // At the start it is the post's own: cut to the tile, drawn as the tile draws it, with its corners.
        assertNear(tile, start.clip)
        assertNear(fillCovering(1.5f, tile), start.content)
        assertEquals(8f, start.corner)
        assertEquals(1f, start.alpha)
        val end = heroFrame(tile, crop = true, aspect = 1.5f, to = full, progress = 1f, corner = 8f)
        assertNear(full, end.clip)
        assertNear(full, end.content)
        assertEquals(0f, end.corner)
        // Halfway, it is halfway between, and keeps the picture's shape.
        val half = heroFrame(tile, crop = true, aspect = 1.5f, to = full, progress = 0.5f, corner = 8f)
        assertEquals(1.5f, half.content.width / half.content.height, 0.001f)
        assertEquals(4f, half.corner)
    }

    @Test
    fun aPictureShownWholeInItsBoxStartsWhole() {
        // The Trivia question's picture is shown whole in its box, not cut.
        val box = Rect(0f, 100f, 400f, 300f)
        val start = heroFrame(box, crop = false, aspect = 1.5f, to = fitInside(1.5f, screen), progress = 0f, corner = 8f)
        assertNear(fitInside(1.5f, box), start.content)
    }

    @Test
    fun withNoPostToComeFromItGrowsALittleAsItFadesIn() {
        val full = fitInside(1.5f, screen)
        val start = heroFrame(null, crop = true, aspect = 1.5f, to = full, progress = 0f, corner = 8f)
        assertEquals(0f, start.alpha)
        assertNear(full.movedBy(Offset.Zero, 0.9f), start.clip)
        val end = heroFrame(null, crop = true, aspect = 1.5f, to = full, progress = 1f, corner = 8f)
        assertEquals(1f, end.alpha)
        assertNear(full, end.clip)
    }

    @Test
    fun aDraggedPictureIsSmallerAndFollowsTheFinger() {
        val moved = Rect(0f, 0f, 100f, 100f).movedBy(Offset(10f, 40f), 0.5f)
        assertNear(Rect(35f, 65f, 85f, 115f), moved)
    }

    @Test
    fun lettingGoClosesItWhenFarEnoughOrFlicked() {
        val far = 100f
        val flick = 1000f
        // Not far, not fast: it goes back.
        assertFalse(closesOnRelease(40f, 200f, far, flick))
        // Far enough, either way.
        assertTrue(closesOnRelease(120f, 0f, far, flick))
        assertTrue(closesOnRelease(-120f, 0f, far, flick))
        // A flick the way it was dragged closes it, however short.
        assertTrue(closesOnRelease(20f, 1500f, far, flick))
        assertTrue(closesOnRelease(-20f, -1500f, far, flick))
        // A flick back the other way keeps it open, however far.
        assertFalse(closesOnRelease(150f, -1500f, far, flick))
        // A flick with nothing dragged does nothing.
        assertFalse(closesOnRelease(0f, 1500f, far, flick))
    }

    @Test
    fun withReduceMotionAClipCutsBetweenThePostAndTheScreen() {
        val card = Rect(20f, 300f, 260f, 620f)
        // While the screen behind darkens it stays in the post, whole and opaque: never black, never moving.
        for (progress in listOf(0f, 0.5f, 0.99f)) {
            val frame = cutFrame(card, screen, full = false, progress = progress)
            assertNear(card, frame.clip)
            assertEquals(1f, frame.alpha)
        }
        // Then full screen at once.
        val full = cutFrame(card, screen, full = true, progress = 1f)
        assertNear(screen, full.clip)
        assertEquals(1f, full.alpha)
        // With no post to go back to, it fades in place.
        val alone = cutFrame(null, screen, full = false, progress = 0.5f)
        assertNear(screen, alone.clip)
        assertEquals(0.5f, alone.alpha)
    }
}

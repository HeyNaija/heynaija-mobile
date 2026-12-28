package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ng.heynaija.app.api.PostImage

/** The same rule as the web's (apps/web/tests/media-row.test.mjs), on the same shapes. */
class MediaRowTest {
    private fun of(vararg sizes: Pair<Int, Int>) = mediaRow(sizes.map { (w, h) -> PostImage(src = "/media/$w-$h", width = w, height = h) })

    @Test
    fun twoTallPicturesSitSideBySide() {
        val row = of(1080 to 1350, 1080 to 1350)
        assertFalse(row.slides)
        assertEquals(1.6f, row.ratio, 0.01f)
        assertEquals(listOf(0.8f, 0.8f), row.shapes)
    }

    @Test
    fun twoWidePicturesSlide() {
        val row = of(1600 to 1200, 1600 to 1200)
        assertTrue(row.slides)
        assertEquals(0.68f, 1 / row.ratio, 0.01f)
        assertEquals(20f / 17f, row.shapes[0], 0.01f)
    }

    @Test
    fun threeOrFourSlideAsTallAsEachOther() {
        val tall = of(1080 to 1350, 1080 to 1350, 1080 to 1350)
        assertTrue(tall.slides)
        assertEquals(0.75f, 1 / tall.ratio, 0.01f)
        assertEquals(0.8f, tall.shapes[2], 0.01f)
        // Wide ones after a tall one keep its height, cut at the sides.
        val mixed = of(1080 to 1350, 1080 to 718, 1080 to 718)
        assertEquals(0.75f, 1 / mixed.ratio, 0.01f)
        assertEquals(1.067f, mixed.shapes[1], 0.01f)
    }

    // Four squares, 200 px tall, in a post 268 wide with 16 at each side: 4 px between them.
    private var at = 0f
    private val stops = SlideStops(List(4) { 1f }, { at }, { 300 }, { 844 - 300 }, side = 16f, gap = 4f, flick = 400f).also { it.height = 200 }

    @Test
    fun itRestsWithAPictureInTheMiddleOrAtAnEnd() {
        assertEquals(listOf(0f, 170f, 374f, 544f), List(4, stops::stop))
    }

    @Test
    fun aFlickMovesOnOnePictureAndASlowReleaseGoesToTheNearest() {
        at = 40f
        assertEquals(130f, stops.calculateSnapOffset(1000f))
        assertEquals(-40f, stops.calculateSnapOffset(-1000f))
        assertEquals(-40f, stops.calculateSnapOffset(0f))
        at = 120f
        assertEquals(50f, stops.calculateSnapOffset(0f))
        // At the end, a flick further stays there.
        at = 544f
        assertEquals(0f, stops.calculateSnapOffset(1000f))
    }
}

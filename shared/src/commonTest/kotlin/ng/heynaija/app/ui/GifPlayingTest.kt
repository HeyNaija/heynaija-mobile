package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** As on the web (gif-motion.ts). */
class GifPlayingTest {
    @Test
    fun playsUnlessTheDeviceAsksForLessMotion() {
        assertTrue(gifPlaying(choice = null, reducedMotion = false))
        assertFalse(gifPlaying(choice = null, reducedMotion = true))
    }

    @Test
    fun theReadersChoiceWins() {
        assertTrue(gifPlaying(choice = true, reducedMotion = true))
        assertFalse(gifPlaying(choice = false, reducedMotion = false))
    }
}

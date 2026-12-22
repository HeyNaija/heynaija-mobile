package ng.heynaija.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ColorsTest {
    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (max(x, y) + 0.05f) / (min(x, y) + 0.05f)
    }

    @Test
    fun textReadsOnEveryLayer() {
        for (c in listOf(LightColors, DarkColors, DarkColors.floating)) {
            for (ground in listOf(c.bg, c.surface, c.panel)) {
                for (text in listOf(c.ink, c.muted, c.accentStrong, c.danger)) {
                    assertTrue(contrast(text, ground) >= 4.5f, "dark=${c.dark}: $text on $ground is ${contrast(text, ground)}")
                }
            }
            assertTrue(contrast(c.accentInk, c.accent) >= 4.5f)
            assertTrue(contrast(c.accentStrong, c.accentSoft) >= 4.5f)
        }
    }

    @Test
    fun inDarkEachLayerIsLighterThanTheOneUnderIt() {
        val layers = listOf(DarkColors.bg, DarkColors.surface, DarkColors.floating.surface, DarkColors.floating.panel)
        assertEquals(layers.sortedBy { it.luminance() }, layers)
        assertTrue(DarkColors.panel.luminance() > DarkColors.surface.luminance())
    }

    @Test
    fun whatFloatsStepsUpOnceAndOnlyInDark() {
        assertEquals(LightColors, LightColors.floating)
        assertEquals(DarkColors.floating, DarkColors.floating.floating)
    }
}

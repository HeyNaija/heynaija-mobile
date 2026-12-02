package ng.heynaija.app.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import ng.heynaija.app.ui.addLink

/** Where the Link button puts its link when the box has lost its selection to the panel. */
class LinkPanelTest {
    @Test
    fun theLinkGoesOverTheWordsSelectedWhenThePanelOpened() {
        // "this" was selected; the box then lost its selection to the panel's fields.
        val panel = LinkPanel(words = "this", link = "punchng.com", start = 5, end = 9)
        val added = addLink("Read this now", panel.start, panel.end, panel.words, "https://punchng.com", emptyList())
        assertEquals("Read this now", added.text)
        assertEquals(5, added.links.single().start)
        assertEquals(4, added.links.single().length)
    }

    @Test
    fun theSelectionMovesWithTheAddressDrawnShortBeforeIt() {
        val long = "See https://example.com/a/very/long/path/to/a/page then this"
        val url = "https://example.com/a/very/long/path/to/a/page"
        val label = "example.com/a/very/long/path/to/…"
        val short = long.replace(url, label)
        val panel = LinkPanel(start = long.indexOf("this"), end = long.length).over(4, 4 + url.length, label.length)
        assertEquals("this", short.substring(panel.start, panel.end))
        // Before the edit it stays; an edit over it puts the link after what replaced it.
        assertEquals(LinkPanel(start = 0, end = 3), LinkPanel(start = 0, end = 3).over(4, 50, 33))
        assertEquals(LinkPanel(start = 9, end = 9), LinkPanel(start = 5, end = 9).over(4, 8, 5))
    }
}

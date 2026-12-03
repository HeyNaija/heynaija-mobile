package ng.heynaija.app.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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

    @Test
    fun closingKeepsWhatWasTypedAndOpeningBringsItBack() {
        val typed = LinkPanel(words = "this article", link = "punchng.com", error = "That is not a web address.", start = 4, end = 4)
        val kept = typed.kept()
        assertEquals(LinkPanel(words = "this article", link = "punchng.com", start = 4, end = 4), kept)
        // Opened again with nothing selected, somewhere else in the box: the same words and address, at the new place.
        assertEquals(LinkPanel(words = "this article", link = "punchng.com", start = 9, end = 9), linkPanelFor("Read the news", 9, 9, kept))
    }

    @Test
    fun wordsSelectedInTheBoxComeBeforeTheKeptOnes() {
        val kept = LinkPanel(words = "this article", link = "punchng.com")
        assertEquals(LinkPanel(words = "news", link = "punchng.com", start = 9, end = 13), linkPanelFor("Read the news", 13, 9, kept))
        // A selection over two lines carries no words, so the kept ones come back.
        assertEquals("this article", linkPanelFor("Read\nthe news", 0, 8, kept).words)
    }

    @Test
    fun anEmptyPanelIsNotKept() {
        assertNull(LinkPanel(words = " ", link = "").kept())
        assertEquals(LinkPanel(start = 0, end = 4), linkPanelFor("Read", 0, 4, null).copy(words = ""))
        assertEquals("Read", linkPanelFor("Read", 0, 4, null).words)
    }
}

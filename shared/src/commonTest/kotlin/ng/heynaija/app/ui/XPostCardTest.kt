package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import ng.heynaija.app.api.LinkPreview

/** The lines of an X post's card (ADR 0058 in the web repository). */
class XPostCardTest {
    private val now = Instant.parse("2026-12-26T12:00:00Z")
    private fun card(title: String = "SpaceX", handle: String? = "@SpaceX", postedAt: String? = "2024-10-13T12:33:11.085Z") =
        LinkPreview(url = "https://x.com/SpaceX/status/1", title = title, kind = "post", highlight = handle, postedAt = postedAt)

    private fun under(card: LinkPreview) = handleAndTime(card, now, TimeZone.UTC)

    @Test
    fun saysWhoAndWhen() {
        assertEquals("@SpaceX · 13 Oct 2024", under(card()))
        assertEquals("@SpaceX · 3h", under(card(postedAt = "2026-12-26T09:00:00Z")))
    }

    @Test
    fun leavesOutWhatIsMissingOrAlreadySaid() {
        assertEquals("@SpaceX", under(card(postedAt = null)))
        assertEquals("@SpaceX", under(card(postedAt = "yesterday")))
        assertEquals("13 Oct 2024", under(card(title = "@SpaceX")))
        assertEquals("", under(card(handle = null, postedAt = null)))
    }

    @Test
    fun saysWhenThereIsMoreToSeeOnX() {
        assertEquals("View on X", seeOnX(hasMedia = false))
        assertEquals("See the picture or video on X", seeOnX(hasMedia = true))
    }
}

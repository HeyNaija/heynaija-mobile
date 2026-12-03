package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ng.heynaija.app.api.LinkImage
import ng.heynaija.app.api.LinkPreview
import ng.heynaija.app.api.Post
import ng.heynaija.app.compose.ComposeState
import ng.heynaija.app.compose.DraftGif
import ng.heynaija.app.compose.offersMark

/** A link card with a picture on a post marked sensitive (the web's post-item.tsx and composer.tsx, 274bcc2). */
class SensitiveLinkCardTest {
    private val withPicture = LinkPreview(url = "https://punchng.com/a", title = "A story", image = LinkImage("link-previews/a.jpg", 1200, 630))
    private val noPicture = withPicture.copy(image = null)

    private fun post(coverMedia: Boolean, linkPreview: LinkPreview? = null) =
        Post(id = "p", createdAt = "2026-12-03T00:00:00.000Z", coverMedia = coverMedia, linkPreview = linkPreview)

    @Test
    fun aCardWithAPictureIsCoveredOnAPostMarkedSensitive() {
        assertTrue(post(coverMedia = true, linkPreview = withPicture).coversLinkCard)
    }

    @Test
    fun aCardWithoutAPictureIsNotCovered() {
        // There is nothing in it to hide: its title and site are text, which is never covered.
        assertFalse(post(coverMedia = true, linkPreview = noPicture).coversLinkCard)
    }

    @Test
    fun aCardIsNotCoveredWhenTheReaderNeedsNoCover() {
        // The API says when to cover: not on a post that is not marked, nor for an adult who chose to see such media, nor for its author.
        assertFalse(post(coverMedia = false, linkPreview = withPicture).coversLinkCard)
        assertFalse(post(coverMedia = true).coversLinkCard)
    }

    @Test
    fun theComposerOffersTheMarkOnceACardWithAPictureShows() {
        val text = ComposeState(text = "Look https://punchng.com/a")
        assertTrue(offersMark(text, withPicture))
        assertFalse(offersMark(text, noPicture), "a card without a picture has nothing to cover")
        assertFalse(offersMark(text, null), "plain text has nothing to cover")
        val gif = DraftGif("giphy", "g1", "https://media.giphy.com/g1.gif", "https://media.giphy.com/g1.png", 480, 270)
        assertTrue(offersMark(ComposeState(gif = gif), null), "as before, a GIF is offered it")
    }
}

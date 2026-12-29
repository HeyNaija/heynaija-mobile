package ng.heynaija.app.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.TimeZone
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.PostImage
import ng.heynaija.app.api.PostLink
import ng.heynaija.app.api.TextLink
import ng.heynaija.app.api.ViewerEdit
import ng.heynaija.app.ui.ShortLink

/** The composer on the member's own post (web ADR 0059). */
class EditPostTest {
    private val address = "https://example.com/roads/closures/third-mainland"
    private val post = Post(
        id = "p1",
        text = "Read this: $address",
        createdAt = "2026-11-06T11:00:00.000Z",
        links = listOf(PostLink(5, 4, "https://punchng.com/", words = true), PostLink(11, address.length, address)),
        viewerEdit = ViewerEdit("2026-11-06T12:05:00.000Z", 5),
    )
    private val opened = ComposeState(text = post.text, wordLinks = post.wordLinks)

    @Test
    fun opensWithOnlyTheLinksBehindWords() {
        assertEquals(listOf(TextLink(5, 4, "https://punchng.com/")), post.wordLinks)
        assertFalse(changes(post, opened))
    }

    @Test
    fun anAddressDrawnShortOrASpaceAtTheEndIsNoChange() {
        val label = "example.com/roads/closures/thir…"
        assertFalse(changes(post, opened.copy(text = "Read this: $label", short = ShortLink(label, address))))
        assertFalse(changes(post, opened.copy(text = post.text + "\n")))
    }

    @Test
    fun otherWordsOrAnotherLinkBehindThemIsAChange() {
        assertTrue(changes(post, opened.copy(text = "Read this now: $address")))
        assertTrue(changes(post, opened.copy(wordLinks = listOf(TextLink(5, 4, "https://guardian.ng/")))))
        assertTrue(changes(post, opened.copy(wordLinks = emptyList())))
    }

    @Test
    fun saysUntilWhenAndHowManyEditsAreLeft() {
        val lagos = TimeZone.of("Africa/Lagos")
        assertEquals("You can edit this post until 1:05 pm. You have 5 edits left.", editNote(post, lagos))
        val last = post.copy(viewerEdit = ViewerEdit("2026-11-06T12:05:00.000Z", 1), images = listOf(PostImage(src = "/media/posts/p1", width = 4, height = 3)))
        assertEquals("You can edit this post until 1:05 pm. This is your last edit. Its pictures and video stay as you posted them.", editNote(last, lagos))
        assertNull(editNote(post.copy(viewerEdit = null), lagos))
    }

    @Test
    fun saysWhyAnEditWasRefused() {
        assertEquals("You have used all your edits on this post, so this change was not saved.", editRefusal("edits_used"))
        assertEquals(TEXT_LINKS_REFUSED, editRefusal("text_links_invalid"))
        assertNull(editRefusal("something_new"))
        assertNull(editRefusal(null))
    }
}

package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ng.heynaija.app.api.Post

/** Show more shows the rest of a long post in place, as on the web (its posting.spec.ts). */
class LongPostTest {
    @Test
    fun aLongPostIsShortUntilShowMoreThenWhole() {
        val shown = ShownInFull()
        assertFalse(shown.has("a"))
        shown.show("a")
        assertTrue(shown.has("a"))
        assertFalse(shown.has("b"))
    }

    @Test
    fun showingItAgainChangesNothing() {
        val shown = ShownInFull(max = 2)
        shown.show("a")
        shown.show("a")
        shown.show("b")
        // "a" went in once, so the limit of two still holds both.
        assertTrue(shown.has("a"))
        assertTrue(shown.has("b"))
    }

    @Test
    fun pastTheLimitThePostOpenedLongestAgoIsShortenedAgain() {
        val shown = ShownInFull(max = 3)
        listOf("a", "b", "c", "d").forEach(shown::show)
        assertEquals(listOf(false, true, true, true), listOf("a", "b", "c", "d").map(shown::has))
    }

    @Test
    fun aSessionKeepsPlenty() {
        assertEquals(500, SHOWN_IN_FULL_MAX)
    }

    @Test
    fun screenReadersHearWhoseItIs() {
        val post = Post(id = "p", createdAt = "2026-12-12T00:00:00.000Z", authorHandle = "ada")
        assertEquals("Show more of this post by @ada", showMoreLabel(post))
        assertEquals("Show more of this reply by @ada", showMoreLabel(post.copy(replyParentId = "q")))
    }
}

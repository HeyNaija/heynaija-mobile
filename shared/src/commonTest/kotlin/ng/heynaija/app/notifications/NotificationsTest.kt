package ng.heynaija.app.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ng.heynaija.app.api.MemberSummary
import ng.heynaija.app.api.Notification
import ng.heynaija.app.api.NotificationPage
import ng.heynaija.app.api.NotificationPost
import ng.heynaija.app.nav.Route
import ng.heynaija.app.ui.Icons

class NotificationsTest {
    private fun n(id: String, read: Boolean = false) = Notification(id = id, kind = "like", createdAt = "2026-11-10T12:00:00Z", read = read)

    private fun shown(vararg items: Notification, cursor: String? = null) = NotificationsState(items.toList(), cursor, loaded = true)

    @Test
    fun newOnesGoAboveAndOlderPagesStay() {
        // Two pages were loaded; c, d and e are on the newest page again, below two new ones.
        val before = shown(n("c"), n("d"), n("e"), n("f"), n("g"), cursor = "after-g")
        val after = withNewest(before, NotificationPage(listOf(n("a"), n("b"), n("c", true), n("d", true), n("e", true)), cursor = "after-e"))
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g"), after.items.map { it.id })
        assertEquals("after-g", after.cursor)
    }

    @Test
    fun thoseSeenBelowShowAsReadToo() {
        val before = shown(n("c"), n("d"), n("e"), cursor = "after-e")
        val after = withNewest(before, NotificationPage(listOf(n("a"), n("b"), n("c", true)), cursor = "after-c"))
        assertEquals(listOf(false, false, true, true, true), after.items.map { it.read })
    }

    @Test
    fun belowStaysUnreadWhenTheWholeNewPageIs() {
        val before = shown(n("c"), n("d"), cursor = "after-d")
        val after = withNewest(before, NotificationPage(listOf(n("a"), n("b"), n("c")), cursor = "after-c"))
        assertEquals(listOf(false, false, false, false), after.items.map { it.read })
    }

    @Test
    fun theNewPageAloneWhenNothingWasLoadedBelowIt() {
        val before = shown(n("b"), n("c"))
        val after = withNewest(before, NotificationPage(listOf(n("a"), n("b", true), n("c", true)), cursor = "after-c"))
        assertEquals(listOf("a", "b", "c"), after.items.map { it.id })
        assertEquals("after-c", after.cursor)
    }

    @Test
    fun startsAgainWithNothingInCommon() {
        val before = shown(n("x"), n("y"), cursor = "after-y")
        val after = withNewest(before, NotificationPage(listOf(n("a"), n("b")), cursor = "after-b"))
        assertEquals(listOf("a", "b"), after.items.map { it.id })
        assertEquals("after-b", after.cursor)
    }

    @Test
    fun oneGoneFromTheServerGoesFromTheList() {
        // d's post was deleted.
        val before = shown(n("b"), n("c"), n("d"), n("e"), n("f"), cursor = "after-f")
        val after = withNewest(before, NotificationPage(listOf(n("a"), n("b", true), n("c", true), n("e", true)), cursor = "after-e"))
        assertEquals(listOf("a", "b", "c", "e", "f"), after.items.map { it.id })
    }

    @Test
    fun aBellsNewPostReadsAsPostedAndOpensThePost() {
        val n = Notification(
            id = "n1",
            kind = "new_post",
            createdAt = "2026-12-11T12:00:00Z",
            actor = MemberSummary(handle = "ada", displayName = "Ada"),
            post = NotificationPost(id = "p1", excerpt = "Jollof is ready"),
        )

        assertEquals(Icons.Bell to "posted", describe(n))
        assertEquals(Route.Thread("p1"), target(n))
        assertEquals("View post", destination(n))
        assertTrue("new_post" in EXCERPT_KINDS)
    }

    @Test
    fun anUnverifiedResultLabelReadsAsSuchAndOpensThePost() {
        val n = Notification(
            id = "n1",
            kind = "post_unverified",
            createdAt = "2026-12-18T12:00:00Z",
            post = NotificationPost(id = "p1", excerpt = "Ward 4 result"),
        )

        assertEquals(
            Icons.Shield to "A moderator labelled your post as an unverified result. It stays up. Readers see a link to INEC’s IReV to check the figures.",
            describe(n),
        )
        assertEquals(Route.Thread("p1"), target(n))
    }

    @Test
    fun chessNotificationsShowOnlyToAMemberWithGames() {
        val items = listOf(n("a"), Notification(id = "c", kind = "chess_challenge", createdAt = "2026-11-10T12:00:00Z"), Notification(id = "g", kind = "chess_game_started", createdAt = "2026-11-10T12:00:00Z"))
        assertEquals(listOf("a", "c", "g"), visibleNotifications(items, games = true).map { it.id })
        assertEquals(listOf("a"), visibleNotifications(items, games = false).map { it.id })
    }
}

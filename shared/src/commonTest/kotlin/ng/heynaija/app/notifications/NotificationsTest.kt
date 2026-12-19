package ng.heynaija.app.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.TimeZone
import ng.heynaija.app.api.CONCERN_REASONS
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.MemberSummary
import ng.heynaija.app.api.Notification
import ng.heynaija.app.api.NotificationGist
import ng.heynaija.app.api.NotificationPage
import ng.heynaija.app.api.NotificationPost
import ng.heynaija.app.api.NotificationSchool
import ng.heynaija.app.api.REPORT_REASONS
import ng.heynaija.app.gists.withWho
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

    private val lagos = TimeZone.of("Africa/Lagos")

    private fun reminder(detail: String, status: String = "ended", actor: MemberSummary? = MemberSummary(handle = "ada", displayName = "Ada")) = Notification(
        id = "n1",
        kind = "gist_reminder",
        createdAt = "2027-01-08T18:00:00Z",
        actor = actor,
        detail = detail,
        gist = NotificationGist(id = "g1", title = "Jollof wars", status = status, scheduledFor = "2027-01-08T18:00:00.000Z"),
    )

    /** The sentence as the card shows it: who, then what. */
    private fun sentence(n: Notification) = n.actor?.let { withWho(it.displayName ?: "@${it.handle}", describe(n, lagos).second) } ?: describe(n, lagos).second

    @Test
    fun aGistReminderSaysWhatHappenedToTheGist() {
        assertEquals("Ada’s Gist has started: Jollof wars", sentence(reminder("started", status = "live")))
        assertEquals("Ada moved their Gist to Fri, 8 Jan, 7:00 pm: Jollof wars", sentence(reminder("moved", status = "scheduled")))
        assertEquals("Ada cancelled their Gist: Jollof wars", sentence(reminder("cancelled")))
        assertEquals("Ada’s Gist did not take place: Jollof wars", sentence(reminder("missed")))
        // Who is the display name, or the handle, as for every other kind.
        assertEquals("@ada cancelled their Gist: Jollof wars", sentence(reminder("cancelled", actor = MemberSummary(handle = "ada"))))
        // With no one to name, the sentence still stands.
        assertEquals("The host’s Gist has started: Jollof wars", sentence(reminder("started", actor = null)))
    }

    @Test
    fun aGistReminderOpensTheGistAndOffersToJoinOnlyWhileItIsLive() {
        assertEquals(Route.Gist("g1"), target(reminder("started", status = "live")))
        assertEquals("Join the Gist", destination(reminder("started", status = "live")))
        // Started, but over by the time it is read.
        assertEquals("View the Gist", destination(reminder("started", status = "ended")))
        for (detail in listOf("moved", "cancelled", "missed")) {
            assertEquals(Route.Gist("g1"), target(reminder(detail)))
            assertEquals("View the Gist", destination(reminder(detail)))
        }
        assertTrue("gist_reminder" !in EXCERPT_KINDS)
    }

    @Test
    fun aGistReminderDecodesWithItsGistAndOthersWithout() {
        val decoded = HeyNaijaApi.json.decodeFromString(
            NotificationPage.serializer(),
            """{ "notifications": [
                { "id": "n1", "kind": "gist_reminder", "createdAt": "2027-01-08T18:00:00Z", "read": false,
                  "actor": { "handle": "ada", "displayName": "Ada", "avatar": null }, "detail": "moved",
                  "gist": { "id": "g1", "title": "Jollof wars", "status": "scheduled", "scheduledFor": "2027-01-09T18:00:00.000Z" } },
                { "id": "n2", "kind": "like", "createdAt": "2027-01-08T18:00:00Z", "gist": null }
            ], "cursor": null }""",
        )
        assertEquals(NotificationGist("g1", "Jollof wars", "scheduled", "2027-01-09T18:00:00.000Z"), decoded.notifications[0].gist)
        assertNull(decoded.notifications[1].gist)
    }

    @Test
    fun aPostRemovedUnderRuleSevenSaysWhy() {
        val removed = Notification(id = "r1", kind = "post_removed", createdAt = "2027-01-16T12:00:00Z", detail = "false_election_info")
        assertEquals(Icons.Shield to "A moderator removed your post for false election information.", describe(removed))
        // A reason this app does not know yet still reads as a reason.
        assertEquals(
            Icons.Shield to "A moderator removed your post for breaking the community rules.",
            describe(removed.copy(detail = "something_new")),
        )
    }

    @Test
    fun theReportFormListsFalseElectionInformationBeforeSomethingElse() {
        assertEquals("False election information", REPORT_REASONS.toMap()["false_election_info"])
        assertEquals("other", REPORT_REASONS.last().first)
        assertTrue(CONCERN_REASONS.none { it.first == "false_election_info" })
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

    @Test
    fun aFollowFromSomeoneAtYourSchoolSaysTheTie() {
        val decoded = HeyNaijaApi.json.decodeFromString(
            NotificationPage.serializer(),
            """{ "notifications": [
                { "id": "f1", "kind": "follow", "createdAt": "2026-12-19T10:00:00Z", "read": false, "detail": null,
                  "actor": { "handle": "bayo", "displayName": "Bayo", "avatar": null },
                  "school": { "slug": "sda-eleyi-ife", "name": "SDA Eleyi", "tie": "set", "year": 2009 } },
                { "id": "f2", "kind": "follow", "createdAt": "2026-12-19T10:00:00Z", "school": { "slug": "sda", "name": "SDA Eleyi", "tie": "years", "year": null } },
                { "id": "f3", "kind": "follow", "createdAt": "2026-12-19T10:00:00Z", "school": { "slug": "sda", "name": "SDA Eleyi", "tie": "school", "year": null } },
                { "id": "f4", "kind": "follow", "createdAt": "2026-12-19T10:00:00Z", "school": null },
                { "id": "f5", "kind": "follow", "createdAt": "2026-12-19T10:00:00Z" },
                { "id": "l1", "kind": "like", "createdAt": "2026-12-19T10:00:00Z", "school": { "slug": "sda", "name": "SDA Eleyi", "tie": "set", "year": 2009 } }
            ], "cursor": null }""",
        )
        val lines = decoded.notifications.map(::schoolLine)
        assertEquals(
            listOf("From your 2009 set at SDA Eleyi", "From around your years at SDA Eleyi", "From SDA Eleyi", null, null, null),
            lines,
        )
        assertEquals(NotificationSchool("sda-eleyi-ife", "SDA Eleyi", "set", 2009), decoded.notifications[0].school)
    }
}

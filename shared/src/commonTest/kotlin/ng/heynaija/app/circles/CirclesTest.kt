package ng.heynaija.app.circles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import ng.heynaija.app.api.CIRCLE_ALL_YEARS
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.CircleRefusal
import ng.heynaija.app.api.Notification
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.SchoolRef
import ng.heynaija.app.notifications.describe

// The words follow the web's apps/web/tests/circles.test.mjs.
class CirclesTest {
    private val school = SchoolRef("sda-eleyi", "SDA Secondary School, Eleyi")
    private fun circle(
        id: String = "0b4a3c1e-7d2f-4a8b-9c6d-1e2f3a4b5c6d",
        kind: String = "set",
        year: Int? = 2009,
        name: String = "SDA Secondary School, Eleyi · 2009 set",
        school: SchoolRef = this.school,
        joined: Boolean = true,
        lastPostAt: String? = null,
    ) = Circle(id, kind, year, name, school, members = 3, joined = joined, lastPostAt = lastPostAt)

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun aCircleSaysPlainlyWhoCanSeeItAndThatAnyoneCanAddASchool() {
        val set = circlePrivacyText(circle())
        assertTrue(set.startsWith("Only people who added SDA Secondary School, Eleyi and finished there in 2009 can see"), set)
        assertTrue(set.endsWith("HeyNaija doesn’t check who went where, so anyone can add a school."), set)
        assertTrue("chose Anyone from this school" in circlePrivacyText(circle(kind = CIRCLE_ALL_YEARS, year = null)))
        assertTrue("with 2009 as their last year" in circleAloneText(circle()))
        assertTrue("chooses Anyone from this school joins it" in circleAloneText(circle(kind = CIRCLE_ALL_YEARS, year = null)))
    }

    @Test
    fun countsShortNamesAndTheBoxSayTheCirclesOwnWords() {
        assertEquals("Just you so far", circleMembersText(1))
        assertEquals("1,200 people", circleMembersText(1200))
        // Someone who left is not in the count.
        assertEquals("No one now", circleMembersText(0, joined = false))
        assertEquals("1 person", circleMembersText(1, joined = false))
        assertEquals("3 people", circleMembersText(3, joined = false))
        assertEquals("2009 set", circleShortName(circle()))
        assertEquals("All years", circleShortName(circle(kind = CIRCLE_ALL_YEARS, year = null)))
        // Under People the set comes first, so a narrow screen cuts the school's name instead.
        assertEquals("2009 set · SDA Secondary School, Eleyi", circlePeopleSubtitle(circle()))
        assertEquals("All years · SDA Secondary School, Eleyi", circlePeopleSubtitle(circle(kind = CIRCLE_ALL_YEARS, year = null)))
        assertEquals("SDA Secondary School, Eleyi · 2009 set", circlePeopleSubtitle(circle(school = SchoolRef())))
        assertEquals("Say something to your 2009 set", circlePlaceholder(circle()))
        assertEquals("Say something to everyone from SDA Secondary School, Eleyi", circlePlaceholder(circle(kind = CIRCLE_ALL_YEARS, year = null)))
        assertEquals("This post stays in X · 2009 set. Only the people in it can see it.", circleComposerText("X · 2009 set", CircleWriting.Post))
        assertEquals("Replies here stay in X · 2009 set. Only the people in it can see them.", circleComposerText("X · 2009 set", CircleWriting.Reply))
        assertEquals("Updates stay in X · 2009 set. Only the people in it can see them.", circleComposerText("X · 2009 set", CircleWriting.Update))
    }

    @Test
    fun refusalsHaveWordsAndOtherCodesAreLeftToTheCaller() {
        for (code in listOf("not_in_circle", "left_circle", "adults_only", "circle_quote", "circle_community", "circle_mismatch", "circle_repost")) {
            assertNotNull(circlePostRefusal(code), code)
        }
        assertNull(circlePostRefusal("reply_not_allowed"))
        assertNull(circlePostRefusal(null))
        assertEquals("You’re not in this circle", circleRefusalWords(CircleRefusal.NotInCircle).title)
        assertEquals("Join it again to see its posts and people.", circleRefusalWords(CircleRefusal.LeftCircle).detail)
        assertEquals(CircleRefusal.AdultsOnly, CircleRefusal.of("adults_only"))
        assertNull(CircleRefusal.of("not_found"))
    }

    @Test
    fun yourCirclesTheOnesYouAreInNewestPostFirstThenTheOnesYouLeft() {
        val a = circle(id = "a", name = "A · 2009 set", lastPostAt = "2026-12-01T10:00:00Z")
        val b = circle(id = "b", name = "B · 2010 set", lastPostAt = "2026-12-20T10:00:00Z")
        val c = circle(id = "c", name = "C · 2011 set")
        val d = circle(id = "d", name = "D · all years", joined = false)
        val sorted = sortCircles(listOf(c, a, d, b))
        assertEquals(listOf("b", "a", "c"), sorted.joined.map { it.id })
        assertEquals(listOf("d"), sorted.left.map { it.id })
    }

    @Test
    fun aSchoolsCirclesItsSetsFirst() {
        val all = circle(id = "all", kind = CIRCLE_ALL_YEARS, year = null)
        val set = circle(id = "set")
        val other = circle(id = "other", school = SchoolRef("fgc-enugu", "FGC Enugu"))
        assertEquals(listOf("set", "all"), circlesAt(listOf(all, other, set), "sda-eleyi").map { it.id })
    }

    @Test
    fun aCirclesAnswerAndAPostInOneDecode() {
        val circle = json.decodeFromString<Circle>(
            """{"id":"c1","kind":"all_years","year":null,"name":"SDA · All years","school":{"slug":"sda-eleyi","name":"SDA"},""" +
                """"members":4,"joined":false,"inFollowing":false,"lastPostAt":"2026-12-20T10:00:00.000Z"}""",
        )
        assertEquals(Circle("c1", CIRCLE_ALL_YEARS, null, "SDA · All years", SchoolRef("sda-eleyi", "SDA"), 4, false, false, "2026-12-20T10:00:00.000Z"), circle)
        val post = json.decodeFromString<Post>(
            """{"id":"p1","authorHandle":"ada","text":"Hi","createdAt":"2026-12-20T10:00:00Z","circle":{"id":"c1","name":"SDA · 2009 set","school":"sda-eleyi"}}""",
        )
        assertEquals("SDA · 2009 set", post.circle?.name)
        // A post from an older server, with no circle, still decodes.
        assertNull(json.decodeFromString<Post>("""{"id":"p2","authorHandle":"ada","text":"Hi","createdAt":"2026-12-20T10:00:00Z"}""").circle)
    }

    @Test
    fun aNotificationSaysWhichCircle() {
        val inCircle = json.decodeFromString<Notification>(
            """{"id":"n1","kind":"reply","createdAt":"2026-12-20T10:00:00Z",""" +
                """"post":{"id":"p1","excerpt":"Hi","circle":{"id":"c1","name":"SDA · 2009 set","school":"sda-eleyi"}}}""",
        )
        assertEquals("replied to your post in SDA · 2009 set", describe(inCircle).second)
        val outside = json.decodeFromString<Notification>(
            """{"id":"n2","kind":"like","createdAt":"2026-12-20T10:00:00Z","post":{"id":"p1","excerpt":"Hi"}}""",
        )
        assertEquals("liked your post", describe(outside).second)
    }
}

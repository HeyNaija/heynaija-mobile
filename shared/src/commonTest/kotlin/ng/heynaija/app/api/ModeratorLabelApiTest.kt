package ng.heynaija.app.api

import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** A moderator's label on a post (web ADR 0049): its words come from the API. */
class ModeratorLabelApiTest {
    private val label = """{ "kind": "unverified_result", "title": "Unverified result: check INEC’s IReV",
        "text": "HeyNaija’s moderators have not checked these figures. Only INEC declares results.",
        "link": { "text": "Look up the result forms on IReV", "url": "https://inecelectionresults.ng/", "site": "inecelectionresults.ng" } }"""

    @Test
    fun readsTheLabelOnAPostAndOnItsQuote() = runTest {
        val json = postJson("p1")
            .replace("\"poll\": null,", "\"poll\": null, \"moderatorLabel\": $label,")
            .replace("\"quote\": { \"unavailable\": true }", "\"quote\": { \"id\": \"q1\", \"authorHandle\": \"bayo\", \"text\": \"Ward 4\", \"moderatorLabel\": $label }")
        val server = FakeServer { HttpStatusCode.OK to pageJson(json) }

        val post = server.api.latest().posts.single()

        assertEquals("unverified_result", post.moderatorLabel?.kind)
        assertEquals("Unverified result: check INEC’s IReV", post.moderatorLabel?.title)
        assertEquals("https://inecelectionresults.ng/", post.moderatorLabel?.link?.url)
        assertEquals("inecelectionresults.ng", post.moderatorLabel?.link?.site)
        assertEquals("Unverified result: check INEC’s IReV", post.quote?.moderatorLabel?.title)
    }

    @Test
    fun aLabelOfAKindTheAppDoesNotKnowIsReadTheSameWay() = runTest {
        val json = postJson("p1").replace("\"poll\": null,", "\"poll\": null, \"moderatorLabel\": { \"kind\": \"made_by_ai\", \"title\": \"Made with AI\" },")
        val server = FakeServer { HttpStatusCode.OK to pageJson(json) }

        val post = server.api.latest().posts.single()

        assertEquals("Made with AI", post.moderatorLabel?.title)
        assertNull(post.moderatorLabel?.link)
    }

    @Test
    fun anOlderServerSendsNoLabel() = runTest {
        val server = FakeServer { HttpStatusCode.OK to pageJson(postJson("p1")) }

        val post = server.api.latest().posts.single()

        assertNull(post.moderatorLabel)
    }
}

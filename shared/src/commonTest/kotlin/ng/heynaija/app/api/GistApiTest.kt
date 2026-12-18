package ng.heynaija.app.api

import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

private val gistJson = """
    {
      "id": "g1", "title": "Jollof wars", "status": "live",
      "community": { "id": "c1", "slug": "lagos", "name": "Lagos" },
      "host": { "id": "h1", "handle": "ada", "displayName": "Ada" },
      "speakers": [{ "id": "s1", "handle": "tunde", "displayName": null, "role": "cohost" }],
      "locked": false, "requestsOpen": true, "listenerCap": 500, "listenerCount": 12, "peakListeners": 14,
      "startedAt": "2026-11-07T10:00:00.000Z", "endedAt": null,
      "viewer": { "role": null, "requestedToSpeak": false }
    }
""".trimIndent()

private val HttpRequestData.json get() = (body as TextContent).text

class GistApiTest {
    @Test
    fun readsTheLiveNowList() = runTest {
        val server = FakeServer { HttpStatusCode.OK to """{ "items": [{ "id": "g1", "title": "Jollof wars", "host": { "id": "h1", "handle": "ada", "displayName": null }, "community": null, "listenerCount": 3, "startedAt": null }] }""" }

        val live = server.api.liveGists().single()

        assertEquals("https://test.heynaija.ng/api/v1/gists/live", server.requests.single().url.toString())
        assertEquals("@ada", live.host.name)
        assertNull(live.community)
    }

    @Test
    fun joiningGivesATokenAndTheRoom() = runTest {
        val server = FakeServer { HttpStatusCode.OK to """{ "url": "wss://rtc.heynaija.ng", "token": "jwt", "role": "listener", "gist": $gistJson }""" }

        val joined = server.api.joinGist("g1")

        val request = server.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/v1/gists/g1/join", request.url.encodedPath)
        assertEquals("wss://rtc.heynaija.ng", joined.url)
        assertEquals("cohost", joined.gist.speakers.single().role)
        assertEquals("Lagos", joined.gist.community?.name)
    }

    @Test
    fun aFullGistIsRefusedByName() = runTest {
        val server = FakeServer { HttpStatusCode.Conflict to """{ "code": "gist_full", "message": "This Gist is full." }""" }

        val refusal = assertFailsWith<ApiException> { server.api.joinGist("g1") }

        assertEquals(409, refusal.status)
        assertEquals("gist_full", refusal.code)
    }

    @Test
    fun theHostLocksTheRoomWithAPatch() = runTest {
        val server = FakeServer { HttpStatusCode.OK to gistJson }

        server.api.gistSettings("g1", locked = true)

        val request = server.requests.single()
        assertEquals(HttpMethod.Patch, request.method)
        assertEquals("""{"locked":true}""", request.json)
    }

    @Test
    fun aReplyToAReplyInAGistNamesIt() = runTest {
        val server = FakeServer { HttpStatusCode.Created to """{ "id": "r2" }""" }

        val created = server.api.createGistReply("g1", "True talk", replyTo = "r1")

        val request = server.requests.single()
        assertEquals("/api/v1/gists/g1/replies", request.url.encodedPath)
        assertEquals("""{"text":"True talk","replyTo":"r1"}""", request.json)
        assertEquals("r2", created.id)
    }

    @Test
    fun aReplyCarriesItsLinksBehindWords() = runTest {
        val server = FakeServer { HttpStatusCode.Created to """{ "id": "r3" }""" }

        server.api.createGistReply("g1", "watch this clip", textLinks = listOf(TextLink(6, 9, "https://example.com/clip")))

        assertEquals(
            """{"text":"watch this clip","textLinks":[{"start":6,"length":9,"url":"https://example.com/clip"}]}""",
            server.requests.single().json,
        )
    }

    @Test
    fun aRefusedLinkIsToldByItsCode() = runTest {
        val server = FakeServer {
            HttpStatusCode.BadRequest to """{ "code": "text_links_invalid", "message": "the words of a link cannot include a mention or a hashtag" }"""
        }

        val refused = assertFailsWith<ApiException> {
            server.api.createGistReply("g1", "thanks @bayo", textLinks = listOf(TextLink(0, 12, "https://example.com")))
        }

        assertEquals(400, refused.status)
        assertEquals("text_links_invalid", refused.code)
    }

    @Test
    fun aRepliesPageSaysWhoMayReply() = runTest {
        val server = FakeServer { HttpStatusCode.OK to """{ "replies": [${postJson("r1")}], "cursor": null, "count": 1, "viewerCanReply": true, "viewerIsHost": false, "replyAudience": "following" }""" }

        val page = server.api.gistReplies("g1")

        assertEquals("newest", server.requests.single().url.parameters["order"])
        assertEquals("following", page.replyAudience)
        assertEquals(listOf("r1"), page.replies.map { it.id })
    }

    // ---- scheduled Gists ----

    @Test
    fun aScheduledGistSaysWhenItStartsAndWhetherTheMemberAskedToBeReminded() = runTest {
        val scheduled = gistJson
            .replace("\"status\": \"live\"", "\"status\": \"scheduled\"")
            .replace("\"startedAt\": \"2026-11-07T10:00:00.000Z\"", "\"startedAt\": null, \"scheduledFor\": \"2027-01-08T18:00:00.000Z\", \"reminderCount\": 4")
            .replace("\"requestedToSpeak\": false", "\"requestedToSpeak\": false, \"reminded\": true")
        val server = FakeServer { HttpStatusCode.OK to scheduled }

        val gist = server.api.gist("g1")

        assertEquals("scheduled", gist.status)
        assertEquals("2027-01-08T18:00:00.000Z", gist.scheduledFor)
        assertEquals(4, gist.reminderCount)
        assertNull(gist.startedAt)
        assertTrue(gist.viewer.reminded)
    }

    @Test
    fun aServerFromBeforeSchedulingStillDecodes() = runTest {
        val server = FakeServer { HttpStatusCode.OK to gistJson }

        val gist = server.api.gist("g1")

        assertNull(gist.scheduledFor)
        assertNull(gist.reminderCount)
        assertFalse(gist.viewer.reminded)
    }

    @Test
    fun readsTheComingUpList() = runTest {
        val server = FakeServer {
            HttpStatusCode.OK to """{ "items": [
                { "id": "g1", "title": "Jollof wars", "host": { "id": "h1", "handle": "ada", "displayName": "Ada" },
                  "community": { "id": "c1", "slug": "lagos", "name": "Lagos" }, "scheduledFor": "2027-01-08T18:00:00.000Z", "reminded": true },
                { "id": "g2", "title": "Suya spots", "host": { "id": "h2", "handle": "tunde", "displayName": null },
                  "community": null, "scheduledFor": "2027-01-09T18:00:00.000Z", "reminded": false }
            ] }"""
        }

        val items = server.api.upcomingGists()

        assertEquals("https://test.heynaija.ng/api/v1/gists/upcoming", server.requests.single().url.toString())
        assertEquals(listOf("g1", "g2"), items.map { it.id })
        assertTrue(items[0].reminded)
        assertEquals("Lagos", items[0].community?.name)
        assertEquals("@tunde", items[1].host.name)
    }

    @Test
    fun aReminderIsSetWithAPutAndTakenAwayWithADelete() = runTest {
        val server = FakeServer { HttpStatusCode.NoContent to "" }

        server.api.setGistReminder("g1", true)
        server.api.setGistReminder("g1", false)

        assertEquals(listOf(HttpMethod.Put, HttpMethod.Delete), server.requests.map { it.method })
        assertEquals(listOf("/api/v1/gists/g1/reminder", "/api/v1/gists/g1/reminder"), server.requests.map { it.url.encodedPath })
    }

    @Test
    fun theHostStartsAndCancelsWithAPost() = runTest {
        val server = FakeServer { request ->
            if (request.url.encodedPath.endsWith("/start")) HttpStatusCode.OK to gistJson else HttpStatusCode.NoContent to ""
        }

        val live = server.api.startScheduledGist("g1")
        server.api.cancelGist("g1")

        assertEquals("live", live.status)
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Post), server.requests.map { it.method })
        assertEquals(listOf("/api/v1/gists/g1/start", "/api/v1/gists/g1/cancel"), server.requests.map { it.url.encodedPath })
    }

    @Test
    fun aRefusalKeepsTheFieldsItCarriesBesideItsCode() = runTest {
        val early = FakeServer {
            HttpStatusCode.Conflict to """{ "code": "too_early", "message": "You can start it from 6:45 pm.", "startsAt": "2027-01-08T17:45:00.000Z" }"""
        }
        val tooEarly = assertFailsWith<ApiException> { early.api.startScheduledGist("g1") }
        assertEquals("too_early", tooEarly.code)
        assertEquals("2027-01-08T17:45:00.000Z", tooEarly.detail("startsAt"))
        assertEquals("You can start it from 6:45 pm.", tooEarly.message)

        val hosting = FakeServer { HttpStatusCode.Conflict to """{ "code": "already_hosting", "message": "You already have a live Gist.", "gistId": "g2" }""" }
        assertEquals("g2", assertFailsWith<ApiException> { hosting.api.startScheduledGist("g1") }.detail("gistId"))

        val notStarted = FakeServer { HttpStatusCode.Conflict to """{ "code": "not_started", "message": "This Gist has not started yet.", "startsAt": "2027-01-08T18:00:00.000Z" }""" }
        val refused = assertFailsWith<ApiException> { notStarted.api.joinGist("g1") }
        assertEquals("not_started", refused.code)
        assertEquals("2027-01-08T18:00:00.000Z", refused.detail("startsAt"))
        assertNull(refused.detail("gistId"))
    }
}

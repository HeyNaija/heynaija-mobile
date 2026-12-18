package ng.heynaija.app.gists

import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import ng.heynaija.app.PostChange
import ng.heynaija.app.api.FakeServer

/** A scheduled Gist's room: it is never shown as live until the API says it is. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduledGistRoomTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    // The Gist as the server has it now; each test moves it along.
    private var status = "scheduled"
    private var role: String? = null
    private var reminded = false
    private var startedAt: String? = null
    /** The next action's answer, when the API says no. */
    private var refusal: Pair<HttpStatusCode, String>? = null

    private fun gist() = """
        { "id": "g1", "title": "Jollof wars", "status": "$status", "community": null,
          "host": { "id": "h1", "handle": "amaka", "displayName": "Amaka" }, "speakers": [],
          "locked": false, "requestsOpen": true, "listenerCap": 500, "listenerCount": 0, "peakListeners": 0,
          "startedAt": ${startedAt?.let { "\"$it\"" } ?: "null"}, "endedAt": null,
          "scheduledFor": "2027-01-08T18:00:00.000Z", "reminderCount": ${if (role == "host") "3" else "null"},
          "viewer": { "role": ${role?.let { "\"$it\"" } ?: "null"}, "requestedToSpeak": false, "reminded": $reminded } }
    """.trimIndent()

    private fun refusedOr(answer: () -> Pair<HttpStatusCode, String>) = refusal?.also { refusal = null } ?: answer()

    private val server = FakeServer(dispatcher = dispatcher) { request ->
        when (val path = request.url.encodedPath.removePrefix("/api/v1/gists/g1")) {
            "" -> HttpStatusCode.OK to gist()
            "/reminder" -> refusedOr {
                reminded = request.method == HttpMethod.Put
                HttpStatusCode.NoContent to ""
            }
            "/start" -> refusedOr {
                status = "live"
                startedAt = "2027-01-08T17:50:00.000Z"
                HttpStatusCode.OK to gist()
            }
            "/cancel" -> refusedOr {
                status = "ended"
                HttpStatusCode.NoContent to ""
            }
            "/join" ->
                if (status == "scheduled") HttpStatusCode.Conflict to """{ "code": "not_started", "message": "This Gist has not started yet.", "startsAt": "2027-01-08T18:00:00.000Z" }"""
                else HttpStatusCode.OK to """{ "url": "wss://rtc.test", "token": "jwt", "role": "listener", "gist": ${gist()} }"""
            "/replies" -> HttpStatusCode.OK to """{ "replies": [], "cursor": null, "count": 0, "viewerCanReply": true, "viewerIsHost": false, "replyAudience": "everyone" }"""
            else -> HttpStatusCode.NotFound to """{ "message": "No $path" }"""
        }
    }

    private val said = mutableListOf<String>()

    private fun asked(path: String) = server.requests.count { it.url.encodedPath == "/api/v1/gists/g1$path" }

    private fun scheduled(test: suspend TestScope.(GistRoom) -> Unit) = runTest {
        val room = GistRoom("g1", server.api, null, MutableSharedFlow<PostChange>(), { said += it }, CoroutineScope(SupervisorJob() + dispatcher), debug = false)
        try {
            test(room)
        } finally {
            room.dispose()
        }
    }

    @Test
    fun aScheduledGistLoadsAsScheduledNotLive() = scheduled { room ->
        assertEquals(Phase.Scheduled, room.state.value.phase)
        assertFalse(room.state.value.polling)
        assertEquals("2027-01-08T18:00:00.000Z", room.state.value.view?.scheduledFor)
    }

    @Test
    fun aMemberSetsAReminderAndTakesItAway() = scheduled { room ->
        room.setReminder(true)

        assertTrue(room.state.value.view!!.viewer.reminded)
        assertTrue(reminded)
        assertFalse(room.state.value.reminderBusy)

        room.setReminder(false)

        assertFalse(room.state.value.view!!.viewer.reminded)
        assertFalse(reminded)
        assertEquals(2, asked("/reminder"))
    }

    @Test
    fun aRefusedReminderIsPutBackAndSaysWhy() = scheduled { room ->
        refusal = HttpStatusCode.BadRequest to """{ "code": "invalid", "message": "You are hosting it." }"""

        room.setReminder(true)

        assertFalse(room.state.value.view!!.viewer.reminded)
        assertTrue("You are hosting it." in said)
        assertEquals(Phase.Scheduled, room.state.value.phase)
    }

    @Test
    fun aReminderForAGistThatEndedMeanwhileShowsItEnded() = scheduled { room ->
        status = "ended"
        refusal = HttpStatusCode.Conflict to """{ "code": "gist_ended", "message": "This Gist has ended." }"""

        room.setReminder(true)

        assertEquals(Phase.Ended, room.state.value.phase)
        assertTrue(didNotTakePlace(room.state.value.view!!))
    }

    @Test
    fun itIsLookedAtEveryThirtySecondsWhileItsScreenShowsAndTurnsIntoTheRoomOnceLive() = scheduled { room ->
        // Off screen: nothing is asked.
        val before = asked("")
        advanceTimeBy(SCHEDULED_POLL_MS * 2)
        assertEquals(before, asked(""))

        room.shown(true)
        // Coming on screen is a look of its own.
        assertEquals(before + 1, asked(""))
        advanceTimeBy(SCHEDULED_POLL_MS + POLL_BASE_MS)
        assertEquals(before + 2, asked(""))
        assertEquals(Phase.Scheduled, room.state.value.phase)

        status = "live"
        startedAt = "2027-01-08T18:01:00.000Z"
        advanceTimeBy(SCHEDULED_POLL_MS + POLL_BASE_MS)

        assertEquals(Phase.Prejoin, room.state.value.phase)
        assertEquals("live", room.state.value.view?.status)
        assertTrue("The Gist has started." in said)
        room.shown(false)
    }

    @Test
    fun itEndingWhileTheScreenShowsSaysItDidNotTakePlace() = scheduled { room ->
        room.shown(true)
        status = "ended"

        advanceTimeBy(SCHEDULED_POLL_MS + POLL_BASE_MS)

        assertEquals(Phase.Ended, room.state.value.phase)
        assertTrue("This Gist did not take place." in said)
        room.shown(false)
    }

    @Test
    fun aJoinItRefusesAsNotStartedShowsItScheduledNotAnError() = scheduled { room ->
        room.join()

        assertEquals(Phase.Scheduled, room.state.value.phase)
        assertNull(room.state.value.problem)
        assertFalse(room.state.value.inRoom)
        assertEquals(1, asked("/join"))
        // And it was looked at again, for what it says now.
        assertEquals(2, asked(""))
    }

    @Test
    fun theHostStartsItAndTheRoomShowsWithJoin() = scheduled { room ->
        role = "host"
        room.load()
        assertEquals(3, room.state.value.view?.reminderCount)

        room.startNow()

        assertEquals(Phase.Prejoin, room.state.value.phase)
        assertEquals("live", room.state.value.view?.status)
        assertFalse(room.state.value.busy)
        assertNull(room.state.value.problem)
    }

    @Test
    fun startingTooEarlySaysWhenAndLooksAgain() = scheduled { room ->
        role = "host"
        room.load()
        val looks = asked("")
        refusal = HttpStatusCode.Conflict to """{ "code": "too_early", "message": "You can start it from 6:45 pm.", "startsAt": "2027-01-08T17:45:00.000Z" }"""

        room.startNow()

        assertEquals(Phase.Scheduled, room.state.value.phase)
        assertEquals("You can start it from 6:45 pm.", room.state.value.problem)
        assertEquals(looks + 1, asked(""))
    }

    @Test
    fun startingWhileHostingAnotherOffersTheWayToIt() = scheduled { room ->
        role = "host"
        room.load()
        refusal = HttpStatusCode.Conflict to """{ "code": "already_hosting", "message": "You already have a live Gist.", "gistId": "g2" }"""

        room.startNow()

        assertEquals("g2", room.state.value.hosting)
        assertEquals("You already have a live Gist.", room.state.value.problem)
        assertEquals(Phase.Scheduled, room.state.value.phase)
    }

    @Test
    fun whenLiveKitIsDownTheHostIsToldInTheApisWords() = scheduled { room ->
        role = "host"
        room.load()
        refusal = HttpStatusCode.ServiceUnavailable to """{ "code": "livekit_unavailable", "message": "Gists are not available right now. Try again soon." }"""

        room.startNow()

        assertEquals("Gists are not available right now. Try again soon.", room.state.value.problem)
        assertEquals(Phase.Scheduled, room.state.value.phase)
    }

    @Test
    fun theHostCancelsItAndItDidNotTakePlace() = scheduled { room ->
        role = "host"
        room.load()

        room.cancelScheduled()

        val state = room.state.value
        val view = state.view!!
        assertEquals(Phase.Ended, state.phase)
        assertTrue(didNotTakePlace(view))
        assertEquals("This Gist did not take place", endedHeading(view))
        assertEquals(1, asked("/cancel"))
        assertTrue("Your Gist is cancelled." in said)
    }
}

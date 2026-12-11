package ng.heynaija.app.games.trivia

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import ng.heynaija.app.api.FakeServer
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.TriviaLobby
import ng.heynaija.app.api.TriviaLobbyPerson
import ng.heynaija.app.api.TriviaRound
import ng.heynaija.app.api.TriviaYourAnswer

class TriviaTest {
    @Test
    fun placesAndTimesReadAsTheWebWritesThem() {
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "102nd"), listOf(1, 2, 3, 4, 11, 12, 13, 21, 102).map(::ordinal))
        assertEquals("2.41 s", seconds(2_410))
        assertEquals("0.05 s", seconds(57))
        assertEquals("12.00 s", seconds(12_000))
        assertEquals("0.00 s", seconds(-5))
    }

    @Test
    fun aRoundBeforeItsQuestionOpensHasNoText() {
        // As the API sends it during the countdown: the question is coming, its text is not.
        val json = """{"id":"r1","title":"Anime night","status":"live","startsAt":"2026-11-15T19:00:00.000Z","questions":3,
            "host":{"handle":"sam"},"version":4,"serverTime":"2026-11-15T19:00:01.000Z",
            "you":{"host":false,"canAnswer":true,"points":0},
            "current":{"id":"q1","position":1,"opensAt":"2026-11-15T19:00:03.000Z","closesAt":"2026-11-15T19:00:23.000Z","kind":"choice","prompt":null,"choices":null,"yourAnswer":null},
            "last":null,"standings":[],"yourStanding":null,"final":false}"""
        val round = HeyNaijaApi.json.decodeFromString(TriviaRound.serializer(), json)
        assertEquals(null, round.current?.prompt)
        assertEquals(null, round.current?.choices)
        assertTrue(round.you.canAnswer)
        assertEquals(false, round.over)
        assertEquals(null, round.current?.image)
    }

    @Test
    fun aQuestionsPictureComesWithItOnceItOpens() {
        val picture = """{"src":"/media/posts/m1","alt":"A green-white-green flag","width":900,"height":450,"animated":false}"""
        val json = """{"id":"r1","title":"Flags","status":"live","startsAt":"2026-11-15T19:00:00.000Z","questions":2,
            "host":{"handle":"sam"},"version":5,"serverTime":"2026-11-15T19:00:04.000Z",
            "you":{"host":false,"canAnswer":true,"points":0},
            "current":{"id":"q1","position":1,"opensAt":"2026-11-15T19:00:03.000Z","closesAt":"2026-11-15T19:00:23.000Z","kind":"choice",
              "prompt":"Whose flag is this?","choices":[{"id":1,"text":"Ireland"},{"id":0,"text":"Nigeria"}],"image":$picture,"yourAnswer":null},
            "last":{"id":"q0","position":0,"prompt":"Warm-up","kind":"typed","answer":"Lagos","image":$picture},
            "standings":[],"yourStanding":null,"final":false}"""
        val round = HeyNaijaApi.json.decodeFromString(TriviaRound.serializer(), json)
        val image = round.current?.image
        assertEquals("/media/posts/m1", image?.src)
        assertEquals("A green-white-green flag", image?.alt)
        assertEquals(900, image?.width)
        assertEquals("/media/posts/m1", round.last?.image?.src)
    }

    private val at = Instant.parse("2026-11-22T19:13:00.000Z").toEpochMilliseconds()

    /** A round as the API sends it, with [current] as its question (or null). */
    private fun round(status: String = "live", startsAt: String = "2026-11-22T19:00:00.000Z", current: String? = null) =
        HeyNaijaApi.json.decodeFromString(TriviaRound.serializer(), """{"id":"r1","title":"Shonen Showdown","status":"$status","startsAt":"$startsAt",
            "questions":30,"host":{"handle":"sam"},"version":19,"serverTime":"2026-11-22T19:13:00.000Z",
            "you":{"host":false,"canAnswer":true,"points":0},"current":$current,"last":null,"standings":[],"yourStanding":null,"final":false}""")

    private fun question(opensAt: String, closesAt: String, prompt: String?) =
        """{"id":"q18","position":18,"opensAt":"$opensAt","closesAt":"$closesAt","kind":"choice","prompt":${prompt?.let { "\"$it\"" } ?: "null"},"choices":null,"yourAnswer":null}"""

    @Test
    fun aLateReplyIsGivenUpOnTwoSecondsAfterTheQuestionOpensOrCloses() {
        // The countdown: the text comes as the question opens, 5 s from now.
        val countdown = round(current = question("2026-11-22T19:13:05.000Z", "2026-11-22T19:13:25.000Z", null))
        assertEquals(7_000, waitLimit(countdown, at, 0))
        // The question on screen: the next reply comes as it closes, 15 s from now.
        val open = round(current = question("2026-11-22T19:12:50.000Z", "2026-11-22T19:13:15.000Z", "Who is this?"))
        assertEquals(17_000, waitLimit(open, at, 0))
        // Open by the server's clock but no text here: the server answers at once, so a short wait.
        val missing = round(current = question("2026-11-22T19:12:58.000Z", "2026-11-22T19:13:18.000Z", null))
        assertEquals(LEAST_MS, waitLimit(missing, at, 0))
        // Never past the server's own 25 seconds, with room to spare.
        val far = round(current = question("2026-11-22T19:14:30.000Z", "2026-11-22T19:14:50.000Z", null))
        assertEquals(HOLD_MS, waitLimit(far, at, 0))
    }

    @Test
    fun withoutAQuestionTheScreenAsksAgainEveryTenSecondsWhileTheRoundIsOn() {
        // Before the host starts it, the round can start at any moment.
        assertEquals(NO_TIMES_MS, waitLimit(round(status = "scheduled"), at, 0))
        assertEquals(NO_TIMES_MS, waitLimit(round(status = "live"), at, 0))
        // The host checking typed answers: the results can wait a little.
        assertEquals(HOLD_MS, waitLimit(round(status = "reviewing"), at, 0))
    }

    @Test
    fun eachRequestGivenUpOnInARowGetsLongerSoASlowLineStillGetsThrough() {
        val missing = round(current = question("2026-11-22T19:12:58.000Z", "2026-11-22T19:13:18.000Z", null))
        assertEquals(listOf(4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (0..4).map { waitLimit(missing, at, it) })
    }

    @Test
    fun duringARoundAFailedRequestIsTriedAgainWithinTwoSeconds() {
        val live = round(current = question("2026-11-22T19:13:05.000Z", "2026-11-22T19:13:25.000Z", null))
        assertEquals(listOf(1_000L, 2_000L, 2_000L, 2_000L), (1..4).map { retryPause(live, at, it) })
        // Starting within 10 minutes counts as on.
        assertEquals(2_000L, retryPause(round(status = "scheduled", startsAt = "2026-11-22T19:20:00.000Z"), at, 5))
        // A round days away, or none loaded yet, backs off as before, up to 30 seconds.
        val later = round(status = "scheduled", startsAt = "2026-11-25T19:00:00.000Z")
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (1..7).map { retryPause(later, at, it) })
        assertEquals(30_000L, retryPause(null, at, 9))
    }

    // The waiting room

    /** A round before its first question, with [lobby] as the waiting room's JSON (or no such field at all). */
    private fun scheduled(lobby: String?, version: Long = 7) = HeyNaijaApi.json.decodeFromString(
        TriviaRound.serializer(),
        """{"id":"r1","title":"Shonen Showdown","status":"scheduled","startsAt":"2026-11-22T19:00:00.000Z","questions":30,
            "host":{"handle":"sam"},"version":$version,"serverTime":"2026-11-22T18:55:00.000Z",
            "you":{"host":false,"canAnswer":true,"points":0},"current":null,"last":null,"standings":[],"yourStanding":null,"final":false
            ${lobby?.let { ",\"lobby\":$it" } ?: ""}}""",
    )

    @Test
    fun theWaitingRoomComesWithARoundBeforeItStarts() {
        val round = scheduled(
            """{"stamp":7,"waiting":14,"people":[{"handle":"ada","displayName":"Ada","avatar":"/media/avatars/a1","you":true},
                {"handle":"bayo","displayName":null,"avatar":null,"you":false},{"handle":"chidi"}]}""",
        )
        val lobby = round.lobby!!
        assertEquals(7, lobby.stamp)
        assertEquals(14, lobby.waiting)
        assertEquals(listOf("Ada", "@bayo", "@chidi"), lobby.people.map { it.name })
        assertEquals(listOf(true, false, false), lobby.people.map { it.you })
        assertEquals("/media/avatars/a1", lobby.people[0].avatar)
        assertNull(lobby.people[1].avatar)
        assertNull(lobby.people[2].displayName)
        // An older server leaves it out, and once the round is on the API sends null.
        assertNull(scheduled(null).lobby)
        assertNull(scheduled("null").lobby)
        // Every field of its own may be missing or null and it still reads.
        assertEquals(TriviaLobby(), scheduled("""{"stamp":null,"waiting":null,"people":null}""").lobby)
        assertEquals(TriviaLobby(), scheduled("{}").lobby)
    }

    @Test
    fun theWaitingRoomCountsThoseBeyondTheFacesShown() {
        val twelve = List(12) { TriviaLobbyPerson("p$it", you = it == 0) }
        assertEquals(8, lobbyMore(TriviaLobby(1, 20, twelve)))
        assertEquals(0, lobbyMore(TriviaLobby(1, 12, twelve)))
        // Never below none, whatever the server says.
        assertEquals(0, lobbyMore(TriviaLobby(1, 3, twelve)))
        assertEquals("1,240 waiting", lobbyTitle(TriviaLobby(1, 1_240, twelve)))
        assertEquals("1 waiting", lobbyTitle(TriviaLobby(1, 1, twelve.take(1))))
        assertEquals("Nobody waiting yet", lobbyTitle(TriviaLobby()))
        // "Just you so far" only when the one waiting is the viewer.
        assertTrue(justYou(TriviaLobby(1, 1, twelve.take(1))))
        assertFalse(justYou(TriviaLobby(1, 1, listOf(TriviaLobbyPerson("bayo")))))
        assertFalse(justYou(TriviaLobby(1, 2, twelve.take(2))))
        assertFalse(justYou(TriviaLobby()))
    }

    @Test
    fun aNewerWaitingRoomIsTakenWithoutLosingAnAnswerJustSent() {
        val open = """{"id":"q1","position":1,"opensAt":"2026-11-22T19:00:03.000Z","closesAt":"2026-11-22T19:00:23.000Z","kind":"choice","prompt":"Who?","choices":null,"yourAnswer":null}"""
        val lobby = { stamp: Int, waiting: Int -> """{"stamp":$stamp,"waiting":$waiting,"people":[{"handle":"ada","you":true}]}""" }
        val withLobby = { stamp: Int, waiting: Int ->
            HeyNaijaApi.json.decodeFromString(
                TriviaRound.serializer(),
                """{"id":"r1","title":"Quiz","status":"scheduled","startsAt":"2026-11-22T19:00:00.000Z","host":{"handle":"sam"},"version":7,
                    "serverTime":"2026-11-22T19:00:04.000Z","current":$open,"lobby":${lobby(stamp, waiting)}}""",
            )
        }
        // The screen holds an answer the server's view does not have yet.
        val answered = withLobby(3, 2).let { it.copy(current = it.current!!.copy(yourAnswer = TriviaYourAnswer(choice = 1, ms = 900))) }
        val next = nextRound(answered, withLobby(4, 5))
        assertEquals(1, next.current?.yourAnswer?.choice)
        assertEquals(4, next.lobby?.stamp)
        assertEquals(5, next.lobby?.waiting)
        // Nothing new: the very same round, so nothing is drawn again.
        assertSame(answered, nextRound(answered, withLobby(3, 2)))
        // A new version is taken whole, as before.
        val newer = scheduled(lobby(9, 1), version = 8)
        assertSame(newer, nextRound(answered, newer))
        assertSame(newer, nextRound(null, newer))
        // The waiting room gone (the round under way) is taken too.
        assertNull(nextRound(answered, withLobby(3, 2).copy(lobby = null)).lobby)
    }

    @Test
    fun theRoundScreenSendsTheWaitingRoomItShowsAndLeavesWithoutABody() = runTest {
        val server = FakeServer { request ->
            if (request.method == HttpMethod.Post) HttpStatusCode.NoContent to "" else HttpStatusCode.OK to """{"id":"r1","title":"Quiz","status":"scheduled",
                "startsAt":"2026-11-22T19:00:00.000Z","host":{"handle":"sam"},"serverTime":"2026-11-22T18:55:00.000Z"}"""
        }
        server.api.triviaRound("r1", after = 7, has = "", lobby = 4)
        assertEquals("4", server.requests.last().url.parameters["lobby"])
        server.api.triviaRound("r1", after = 7, has = "")
        assertNull(server.requests.last().url.parameters["lobby"])
        assertEquals("7", server.requests.last().url.parameters["after"])

        server.api.triviaLeave("r1")
        val leave = server.requests.last()
        assertEquals(HttpMethod.Post, leave.method)
        assertEquals("https://test.heynaija.ng/api/v1/games/trivia/rounds/r1/leave", leave.url.toString())
        // The API refuses a JSON type with an empty body.
        assertNull(leave.body.contentType)
        assertNull(leave.headers[HttpHeaders.ContentType])
    }
}

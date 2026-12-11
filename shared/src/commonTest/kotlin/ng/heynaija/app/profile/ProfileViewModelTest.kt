package ng.heynaija.app.profile

import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import ng.heynaija.app.api.FakeServer

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    // One dispatcher for the view model and the API, so every step happens where the test takes it.
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    // What the server holds for the member's view of @ada.
    private var follows = true
    private var bell: Boolean? = false
    /** After a follow, whether the server offers the bell: not on the profile of a minor who does not follow back. */
    private var offeredOnFollow = true
    private var followers = 10
    private var down = false
    private var bellAnswer = HttpStatusCode.NoContent

    private var vm: ProfileViewModel? = null
    /** The bell as the screen showed it when the server was asked to change it. */
    private var shownWhenAsked: Boolean? = null
    private val said = mutableListOf<String>()

    private fun profileJson() = """
        { "id": "m-ada", "handle": "ada", "displayName": "Ada", "bio": "", "avatar": null,
          "joinedAt": "2026-11-01T09:00:00.000Z", "postCount": 3, "followerCount": $followers, "followingCount": 2,
          "isSelf": false, "viewerFollows": $follows, "viewerBlocks": false, "viewerMutes": false,
          "identityBadge": false, "founderBadge": false, "viewerBell": $bell }
    """.trimIndent()

    private val server = FakeServer(token = "t", dispatcher = dispatcher) { request ->
        val put = request.method == HttpMethod.Put
        when (request.url.encodedPath.removePrefix("/api/v1/members/ada")) {
            "" -> if (down) HttpStatusCode.ServiceUnavailable to "{}" else HttpStatusCode.OK to profileJson()
            "/bell" -> {
                shownWhenAsked = vm?.state?.value?.profile?.viewerBell
                if (bellAnswer == HttpStatusCode.NoContent) bell = put
                bellAnswer to if (bellAnswer == HttpStatusCode.NoContent) "" else """{ "message": "Internal server error" }"""
            }
            "/follow" -> {
                follows = put
                bell = if (put && offeredOnFollow) false else null
                HttpStatusCode.NoContent to ""
            }
            else -> HttpStatusCode.NotFound to """{ "message": "No ${request.url.encodedPath}" }"""
        }
    }

    private fun profile() = ProfileViewModel(server.api, "ada", emptyFlow(), { said += it }, {}).also { vm = it }

    private fun ProfileViewModel.bell() = state.value.profile?.viewerBell

    private fun lastBellRequest() = server.requests.last { it.url.encodedPath == "/api/v1/members/ada/bell" }

    @Test
    fun aPullReadsTheProfileAgain() = runTest {
        val vm = profile()
        followers = 11

        vm.refresh()

        assertEquals(11, vm.state.value.profile?.followerCount)
    }

    @Test
    fun aPullThatFailsKeepsTheProfileShown() = runTest {
        val vm = profile()
        down = true

        vm.refresh()

        assertEquals(10, vm.state.value.profile?.followerCount)
        assertFalse(vm.state.value.failed)
    }

    @Test
    fun turningTheBellOnShowsAtOnceAndSaysSo() = runTest {
        val vm = profile()
        assertEquals(false, vm.bell())

        vm.toggleBell()

        assertEquals(true, shownWhenAsked)
        assertEquals(HttpMethod.Put, lastBellRequest().method)
        assertEquals(true, vm.bell())
        assertEquals(listOf(BELL_ON), said)
    }

    @Test
    fun turningTheBellOffSaysSo() = runTest {
        bell = true
        val vm = profile()

        vm.toggleBell()

        assertEquals(false, shownWhenAsked)
        assertEquals(HttpMethod.Delete, lastBellRequest().method)
        assertEquals(false, vm.bell())
        assertEquals(listOf(BELL_OFF), said)
    }

    @Test
    fun aBellThatDidNotWorkGoesBack() = runTest {
        bellAnswer = HttpStatusCode.InternalServerError
        val vm = profile()

        vm.toggleBell()

        assertEquals(true, shownWhenAsked)
        assertEquals(false, vm.bell())
        assertEquals(listOf(BELL_FAILED), said)
    }

    @Test
    fun noBellIsOfferedToSomeoneWhoDoesNotFollow() = runTest {
        follows = false
        bell = null
        val vm = profile()

        vm.toggleBell()

        assertNull(vm.bell())
        assertTrue(server.requests.none { it.url.encodedPath.endsWith("/bell") })
    }

    @Test
    fun unfollowingTakesTheBellAway() = runTest {
        bell = true
        val vm = profile()

        vm.toggleFollow()

        assertFalse(vm.state.value.profile!!.viewerFollows)
        assertNull(vm.bell())
        assertTrue(said.isEmpty())
    }

    @Test
    fun followingOffersTheBellOffWhereTheServerOffersIt() = runTest {
        follows = false
        bell = null
        val vm = profile()

        vm.toggleFollow()

        assertTrue(vm.state.value.profile!!.viewerFollows)
        assertEquals(false, vm.bell())
    }

    @Test
    fun followingAMinorWhoDoesNotFollowBackOffersNoBell() = runTest {
        follows = false
        bell = null
        offeredOnFollow = false
        val vm = profile()

        vm.toggleFollow()

        assertTrue(vm.state.value.profile!!.viewerFollows)
        assertNull(vm.bell())
    }
}

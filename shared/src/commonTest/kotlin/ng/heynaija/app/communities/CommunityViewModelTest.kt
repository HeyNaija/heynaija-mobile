package ng.heynaija.app.communities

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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import ng.heynaija.app.api.FakeServer

@OptIn(ExperimentalCoroutinesApi::class)
class CommunityViewModelTest {
    // One dispatcher for the view model and the API, so every step happens where the test takes it.
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    // What the server holds for the member's view of Lagos.
    private var joined = false
    private var announcements: Boolean? = true
    private var pageDown = false
    private var membershipAnswer = HttpStatusCode.NoContent
    private val said = mutableListOf<String>()

    private val server = FakeServer(token = "t", dispatcher = dispatcher) { request ->
        val put = request.method == HttpMethod.Put
        when (request.url.encodedPath.removePrefix("/api/v1/communities/lagos")) {
            // As the API answers: whether they are told of announcements is null for someone who has not joined.
            "" -> if (pageDown) {
                HttpStatusCode.ServiceUnavailable to "{}"
            } else {
                HttpStatusCode.OK to """
                    { "id": "c1", "slug": "lagos", "name": "Lagos", "memberCount": ${if (joined) 11 else 10},
                      "viewerIsMember": $joined, "viewerGetsAnnouncements": ${if (joined) announcements else null} }
                """.trimIndent()
            }
            "/membership" -> {
                if (membershipAnswer == HttpStatusCode.NoContent) joined = put
                membershipAnswer to if (membershipAnswer == HttpStatusCode.NoContent) "" else """{ "message": "Internal server error" }"""
            }
            "/announcements" -> {
                announcements = put
                HttpStatusCode.NoContent to ""
            }
            else -> HttpStatusCode.NotFound to """{ "message": "No ${request.url.encodedPath}" }"""
        }
    }

    private fun page() = CommunityViewModel(CommunityCalls(server.api, CoroutineScope(dispatcher), { said += it }, { it() }), "lagos")

    private val CommunityViewModel.community get() = state.value.community!!

    @Test
    fun joiningShowsTheBellWithoutLeavingThePage() {
        val vm = page()
        assertNull(vm.community.viewerGetsAnnouncements)

        vm.toggle()

        assertTrue(vm.community.viewerIsMember)
        assertEquals(11, vm.community.memberCount)
        assertEquals(true, vm.community.viewerGetsAnnouncements)
        assertEquals(listOf("Joined Lagos"), said)

        // And it works at once.
        vm.toggleAnnouncements()
        assertEquals(false, vm.community.viewerGetsAnnouncements)
        assertEquals(false, announcements)
    }

    @Test
    fun joiningShowsNoBellWhereThereAreNoAnnouncements() {
        announcements = null
        val vm = page()

        vm.toggle()

        assertTrue(vm.community.viewerIsMember)
        assertNull(vm.community.viewerGetsAnnouncements)
    }

    @Test
    fun joinedStaysJoinedWhenTheBellCannotBeRead() {
        val vm = page()
        pageDown = true

        vm.toggle()

        assertTrue(vm.community.viewerIsMember)
        assertNull(vm.community.viewerGetsAnnouncements)
        assertEquals(listOf("Joined Lagos"), said)
    }

    @Test
    fun aJoinThatFailsIsPutBack() {
        membershipAnswer = HttpStatusCode.InternalServerError
        val vm = page()

        vm.toggle()

        assertFalse(vm.community.viewerIsMember)
        assertEquals(10, vm.community.memberCount)
        assertNull(vm.community.viewerGetsAnnouncements)
        assertEquals(listOf("You could not join Lagos."), said)
    }

    @Test
    fun leavingTakesTheBellAway() {
        joined = true
        val vm = page()
        assertEquals(true, vm.community.viewerGetsAnnouncements)

        vm.toggle()

        assertFalse(vm.community.viewerIsMember)
        assertNull(vm.community.viewerGetsAnnouncements)
    }
}

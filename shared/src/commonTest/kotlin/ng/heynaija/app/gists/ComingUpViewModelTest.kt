package ng.heynaija.app.gists

import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import ng.heynaija.app.api.FakeServer

@OptIn(ExperimentalCoroutinesApi::class)
class ComingUpViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private var list: Pair<HttpStatusCode, String> = HttpStatusCode.OK to """{ "items": [
        { "id": "g1", "title": "Jollof wars", "host": { "id": "h1", "handle": "ada", "displayName": "Ada" }, "community": null, "scheduledFor": "2027-01-08T18:00:00.000Z", "reminded": false },
        { "id": "g2", "title": "Suya spots", "host": { "id": "h2", "handle": "tunde", "displayName": null }, "community": null, "scheduledFor": "2027-01-09T18:00:00.000Z", "reminded": true }
    ] }"""
    private var reminder: Pair<HttpStatusCode, String> = HttpStatusCode.NoContent to ""

    private val server = FakeServer(dispatcher = dispatcher) { request ->
        if (request.url.encodedPath.endsWith("/upcoming")) list else reminder
    }
    private val said = mutableListOf<String>()

    private fun loaded() = ComingUpViewModel(server.api) { said += it }.also { it.load() }

    @Test
    fun theListLoadsAndAFailedLoadShowsNoError() = runTest {
        val vm = loaded()
        assertEquals(listOf("g1", "g2"), vm.items.value.map { it.id })

        list = HttpStatusCode.ServiceUnavailable to """{ "message": "Down" }"""
        vm.load()

        // Nothing said, and what was there stays.
        assertTrue(said.isEmpty())
        assertEquals(listOf("g1", "g2"), vm.items.value.map { it.id })
        assertTrue(ComingUpViewModel(server.api) { said += it }.also { it.load() }.items.value.isEmpty())
    }

    @Test
    fun aReminderShowsAtOnceAndIsSentToTheApi() = runTest {
        val vm = loaded()

        vm.setReminder("g1", true)
        vm.setReminder("g2", false)

        assertEquals(listOf(true, false), vm.items.value.map { it.reminded })
        val sent = server.requests.filter { it.url.encodedPath.endsWith("/reminder") }
        assertEquals(listOf(HttpMethod.Put, HttpMethod.Delete), sent.map { it.method })
        assertEquals(listOf("/api/v1/gists/g1/reminder", "/api/v1/gists/g2/reminder"), sent.map { it.url.encodedPath })
    }

    @Test
    fun aRefusedReminderIsPutBackAndSaysWhy() = runTest {
        val vm = loaded()
        reminder = HttpStatusCode.BadRequest to """{ "code": "invalid", "message": "You are hosting it." }"""

        vm.setReminder("g1", true)

        assertFalse(vm.items.value.first().reminded)
        assertEquals(listOf("You are hosting it."), said)
    }

    @Test
    fun aGistThatEndedMeanwhileLeavesTheList() = runTest {
        val vm = loaded()
        reminder = HttpStatusCode.Conflict to """{ "code": "gist_ended", "message": "This Gist has ended." }"""

        vm.setReminder("g1", true)

        assertEquals(listOf("g2"), vm.items.value.map { it.id })
        assertEquals(listOf("This Gist has ended."), said)
    }
}

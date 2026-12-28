package ng.heynaija.app.thread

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
import kotlinx.coroutines.test.setMain
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.PostVersion

@OptIn(ExperimentalCoroutinesApi::class)
class EditHistoryViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aFailedLoadCanBeTriedAgain() {
        var offline = true
        val vm = EditHistoryViewModel { if (offline) error("offline") else listOf(PostVersion("Now", publishedAt = "2026-11-06T11:00:00.000Z")) }
        assertTrue(vm.state.value.failed)

        offline = false
        vm.load()
        assertFalse(vm.state.value.failed)
        assertEquals("Now", vm.state.value.versions?.single()?.text)
    }

    @Test
    fun aPostThatIsGoneSaysSo() {
        assertTrue(EditHistoryViewModel { throw ApiException(404, null, "Not Found") }.state.value.missing)
    }

    @Test
    fun theVersionsAreNamedNewestFirst() {
        assertEquals(listOf("Now", "Before", "As first posted"), List(3) { versionName(it, 3) })
        assertEquals(listOf("Now", "As first posted"), List(2) { versionName(it, 2) })
        assertEquals("Now", versionName(0, 1))
    }
}

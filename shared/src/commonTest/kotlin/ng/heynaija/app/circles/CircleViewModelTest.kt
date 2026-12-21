package ng.heynaija.app.circles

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
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.CIRCLE_ALL_YEARS
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.CircleAnswer
import ng.heynaija.app.api.CircleRefusal
import ng.heynaija.app.api.SchoolPeoplePage
import ng.heynaija.app.api.SchoolPerson
import ng.heynaija.app.api.SchoolRef

// The circle screens' view models against fake API calls. Main is an unconfined test
// dispatcher, so each call here has finished when it returns.

private val school = SchoolRef("sda-eleyi", "SDA Eleyi")
private fun aCircle(id: String = "c1", joined: Boolean = true, members: Int = 5, inFollowing: Boolean = true, lastPostAt: String? = null) =
    Circle(id, year = 2009, name = "SDA Eleyi · 2009 set", school = school, members = members, joined = joined, inFollowing = inFollowing, lastPostAt = lastPostAt)

private fun fakeCalls(
    /** What the fakes were asked, in order. */
    asked: MutableList<String> = mutableListOf(),
    said: MutableList<String> = mutableListOf(),
    circles: suspend () -> List<Circle> = { emptyList() },
    circle: suspend (String) -> CircleAnswer<Circle> = { CircleAnswer.Shown(aCircle(it)) },
    people: suspend (String, String?) -> CircleAnswer<SchoolPeoplePage> = { _, _ -> CircleAnswer.Shown(SchoolPeoplePage()) },
    leave: suspend (String) -> Unit = {},
    join: suspend (String) -> Unit = {},
    setFollowing: suspend (String, Boolean) -> Unit = { _, _ -> },
    hide: suspend (String, String) -> Unit = { _, _ -> },
    show: suspend (String, String) -> Unit = { _, _ -> },
) = CircleCalls(
    circles = { asked += "circles"; circles() },
    circle = { asked += "circle $it"; circle(it) },
    people = { id, cursor -> asked += "people $id $cursor"; people(id, cursor) },
    leave = { asked += "leave $it"; leave(it) },
    join = { asked += "join $it"; join(it) },
    setFollowing = { id, on -> asked += "following $id $on"; setFollowing(id, on) },
    setFollow = { handle, on -> asked += "follow $handle $on" },
    hide = { slug, handle -> asked += "hide $slug $handle"; hide(slug, handle) },
    show = { slug, handle -> asked += "show $slug $handle"; show(slug, handle) },
    say = { said += it },
    scope = CoroutineScope(Dispatchers.Main),
)

private val busy = ApiException(429, null, "Too many requests")
private val flagOff = ApiException(404, null, "Not Found")

@OptIn(ExperimentalCoroutinesApi::class)
class CircleViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aCircleIsShownOrRefusedOrNotOpen() {
        assertEquals("c1", CircleViewModel("c1", fakeCalls()).state.value.circle?.id)

        val refused = CircleViewModel("c1", fakeCalls(circle = { CircleAnswer.Refused(CircleRefusal.NotInCircle) })).state.value
        assertEquals(CircleRefusal.NotInCircle, refused.refused)
        assertNull(refused.circle)

        val closed = CircleViewModel("c1", fakeCalls(circle = { throw flagOff })).state.value
        assertTrue(closed.notOpen)
        assertFalse(closed.failed)

        val offline = CircleViewModel("c1", fakeCalls(circle = { error("offline") })).state.value
        assertTrue(offline.failed)
        assertFalse(offline.notOpen)
    }

    @Test
    fun theFollowingSwitchChangesAtOnceAndSaysSo() {
        val asked = mutableListOf<String>()
        val vm = CircleViewModel("c1", fakeCalls(asked))

        vm.setFollowing(false)

        assertEquals(false, vm.state.value.circle?.inFollowing)
        assertEquals(CircleDone.FollowingOff, vm.state.value.note)
        assertTrue("following c1 false" in asked)
        assertFalse(vm.state.value.switching)
    }

    @Test
    fun theFollowingSwitchGoesBackWhenTheApiSaysNo() {
        val vm = CircleViewModel("c1", fakeCalls(setFollowing = { _, _ -> throw busy }))

        vm.setFollowing(false)
        assertEquals(true, vm.state.value.circle?.inFollowing)
        assertEquals(CircleDone.Busy, vm.state.value.note)

        val failing = CircleViewModel("c1", fakeCalls(setFollowing = { _, _ -> error("offline") }))
        failing.setFollowing(false)
        assertEquals(true, failing.state.value.circle?.inFollowing)
        assertEquals(CircleDone.Failed, failing.state.value.note)
    }

    @Test
    fun leavingShowsOnlyJoinAgainAndDoesNotSayItTwice() {
        var left = false
        val vm = CircleViewModel("c1", fakeCalls(leave = { left = true }, circle = { CircleAnswer.Shown(aCircle(joined = !left, members = if (left) 4 else 5)) }))

        vm.leave()

        val state = vm.state.value
        assertEquals(false, state.circle?.joined)
        assertEquals(4, state.circle?.members)
        assertEquals(CircleDone.Left, state.done)
        // The Join again panel says "You left this circle": the note does not say it again.
        assertNull(state.note)
        assertFalse(state.working)
    }

    @Test
    fun joiningAgainReadsThePostsAfreshAndSaysSo() {
        var joined = false
        val vm = CircleViewModel("c1", fakeCalls(join = { joined = true }, circle = { CircleAnswer.Shown(aCircle(joined = joined)) }))
        assertEquals(false, vm.state.value.circle?.joined)
        val before = vm.state.value.joins

        vm.join()

        assertEquals(true, vm.state.value.circle?.joined)
        assertEquals(before + 1, vm.state.value.joins)
        assertEquals(CircleDone.Joined, vm.state.value.note)
    }

    @Test
    fun aFailedJoinIsSaidEvenWhileOutOfTheCircle() {
        val vm = CircleViewModel("c1", fakeCalls(join = { throw busy }, circle = { CircleAnswer.Shown(aCircle(joined = false)) }))

        vm.join()

        assertEquals(false, vm.state.value.circle?.joined)
        assertEquals(CircleDone.Busy, vm.state.value.note)
    }

    @Test
    fun postsRefusedLaterShowTheWayBackInOrWhy() {
        val vm = CircleViewModel("c1", fakeCalls())
        vm.postsRefused(CircleRefusal.LeftCircle)
        assertEquals(false, vm.state.value.circle?.joined)
        assertNull(vm.state.value.refused)

        val other = CircleViewModel("c1", fakeCalls())
        other.postsRefused(CircleRefusal.NotInCircle)
        assertEquals(CircleRefusal.NotInCircle, other.state.value.refused)
    }

    @Test
    fun theCircleIsReadAgainOnlyWhenTheScreenShowsAgain() {
        val asked = mutableListOf<String>()
        val vm = CircleViewModel("c1", fakeCalls(asked))
        vm.shown()
        assertEquals(1, asked.count { it == "circle c1" })
        vm.shown()
        assertEquals(2, asked.count { it == "circle c1" })
    }

    @Test
    fun aNoteComesIntoViewOnce() {
        val vm = CircleViewModel("c1", fakeCalls())
        vm.setFollowing(false)
        val notes = vm.state.value.notes
        assertTrue(vm.newNote(notes))
        assertFalse(vm.newNote(notes))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CirclesViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun circlesAreSortedNewestPostFirstWithTheLeftOnesApart() {
        val list = listOf(
            aCircle("old", lastPostAt = "2026-12-01T10:00:00Z"),
            aCircle("left", joined = false),
            aCircle("new", lastPostAt = "2026-12-19T10:00:00Z"),
        )
        val state = CirclesViewModel(fakeCalls(circles = { list })).state.value
        assertEquals(listOf("new", "old"), state.circles?.joined?.map { it.id })
        assertEquals(listOf("left"), state.circles?.left?.map { it.id })
    }

    @Test
    fun closedOrAdultsOnlyOrOffline() {
        assertTrue(CirclesViewModel(fakeCalls(circles = { throw flagOff })).state.value.notOpen)
        assertEquals(
            CircleRefusal.AdultsOnly,
            CirclesViewModel(fakeCalls(circles = { throw ApiException(403, "adults_only", "Circles are for adults.") })).state.value.refused,
        )
        val offline = CirclesViewModel(fakeCalls(circles = { error("offline") })).state.value
        assertTrue(offline.failed)
        assertNull(offline.circles)
    }

    @Test
    fun joinAgainMovesTheCircleUpAndSaysSo() {
        var joined = false
        val asked = mutableListOf<String>()
        val vm = CirclesViewModel(fakeCalls(asked, join = { joined = true }, circles = { listOf(aCircle("c1", joined = joined, members = 3)) }))
        assertEquals(listOf("c1"), vm.state.value.circles?.left?.map { it.id })

        vm.join(vm.state.value.circles!!.left.first())

        assertEquals(listOf("c1"), vm.state.value.circles?.joined?.map { it.id })
        assertTrue(vm.state.value.circles?.left.orEmpty().isEmpty())
        assertEquals(CircleDone.Joined, vm.state.value.done)
        assertTrue(vm.state.value.joining.isEmpty())
        // The list again afterwards, for its counts.
        assertEquals(listOf("circles", "join c1", "circles"), asked)
    }

    @Test
    fun aJoinTooSoonSaysWaitAndKeepsTheCircleWhereItWas() {
        val vm = CirclesViewModel(fakeCalls(join = { throw busy }, circles = { listOf(aCircle("c1", joined = false)) }))
        vm.join(vm.state.value.circles!!.left.first())
        assertEquals(CircleDone.Busy, vm.state.value.done)
        assertEquals(listOf("c1"), vm.state.value.circles?.left?.map { it.id })
    }

    @Test
    fun theListIsReadAgainWhenTheScreenShowsAgain() {
        val asked = mutableListOf<String>()
        val vm = CirclesViewModel(fakeCalls(asked))
        vm.shown()
        assertEquals(listOf("circles"), asked)
        vm.shown()
        assertEquals(listOf("circles", "circles"), asked)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CirclePeopleViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun page(vararg handles: String, cursor: String? = null, total: Int? = null) =
        CircleAnswer.Shown(SchoolPeoplePage(handles.map { SchoolPerson(it) }, cursor, total))

    @Test
    fun pagesFollowTheCursorAndAPersonIsShownOnce() {
        val pages = mapOf(null to page("ada", "bayo", cursor = "c2", total = 3), "c2" to page("bayo", "chidi"))
        val vm = CirclePeopleViewModel("c1", fakeCalls(people = { _, cursor -> pages.getValue(cursor) }))

        vm.loadMore()
        vm.loadMore()

        assertEquals(listOf("ada", "bayo", "chidi"), vm.state.value.people.map { it.handle })
        assertEquals(3, vm.state.value.total)
        assertNull(vm.state.value.cursor)
    }

    @Test
    fun hidingUsesTheCirclesSchoolAndOffersUndo() {
        val asked = mutableListOf<String>()
        val vm = CirclePeopleViewModel("c1", fakeCalls(asked, people = { _, _ -> page("ada", "bayo", total = 2) }))

        vm.hide("ada")

        assertTrue("hide sda-eleyi ada" in asked)
        assertEquals(listOf("bayo"), vm.state.value.people.map { it.handle })
        assertEquals(1, vm.state.value.total)
        assertEquals("ada", vm.state.value.justHid)

        vm.undo()

        assertTrue("show sda-eleyi ada" in asked)
        assertNull(vm.state.value.justHid)
        assertTrue(vm.state.value.shown)
    }

    @Test
    fun aCircleLeftShowsJoinAgainAndThenItsPeople() {
        var joined = false
        val vm = CirclePeopleViewModel(
            "c1",
            fakeCalls(
                join = { joined = true },
                circle = { CircleAnswer.Shown(aCircle(joined = joined)) },
                people = { _, _ -> if (joined) page("ada", total = 1) else CircleAnswer.Refused(CircleRefusal.LeftCircle) },
            ),
        )
        assertEquals(false, vm.state.value.circle?.joined)
        assertTrue(vm.state.value.people.isEmpty())

        vm.join()

        assertEquals(true, vm.state.value.circle?.joined)
        assertEquals(listOf("ada"), vm.state.value.people.map { it.handle })
        assertEquals(CircleDone.Joined, vm.state.value.done)
    }

    @Test
    fun aCircleNotOpenToTheMemberShowsNoPeople() {
        val vm = CirclePeopleViewModel(
            "c1",
            fakeCalls(
                circle = { CircleAnswer.Refused(CircleRefusal.NotInCircle) },
                people = { _, _ -> CircleAnswer.Refused(CircleRefusal.NotInCircle) },
            ),
        )
        assertEquals(CircleRefusal.NotInCircle, vm.state.value.refused)
        assertTrue(vm.state.value.people.isEmpty())
    }

    @Test
    fun othersAreCountedAsTheWebCountsThem() {
        assertEquals("No one else yet", circleOthersText(0))
        assertEquals("1 other person", circleOthersText(1))
        assertEquals("1,204 other people", circleOthersText(1204))
    }

    @Test
    fun anAllYearsCircleIsShortNamed() {
        assertEquals("All years", circleShortName(aCircle().copy(kind = CIRCLE_ALL_YEARS, year = null)))
    }
}

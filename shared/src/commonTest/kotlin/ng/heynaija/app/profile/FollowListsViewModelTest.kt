package ng.heynaija.app.profile

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.FollowList
import ng.heynaija.app.api.FollowListAnswer
import ng.heynaija.app.api.FollowListMember
import ng.heynaija.app.api.FollowListPage
import ng.heynaija.app.api.ListHidden

@OptIn(ExperimentalCoroutinesApi::class)
class FollowListsViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun person(handle: String, follows: Boolean = false) = FollowListMember(handle, viewerFollows = follows)

    private fun shown(vararg handles: String, cursor: String? = null) =
        FollowListAnswer.Shown(FollowListPage(handles.map { person(it) }, cursor))

    private val said = mutableListOf<String>()

    private fun viewModel(
        first: FollowList = FollowList.Followers,
        setFollow: suspend (String, Boolean) -> Unit = { _, _ -> },
        load: suspend (FollowList, String?) -> FollowListAnswer,
    ) = FollowListsViewModel(first, load, setFollow, say = { said += it })

    private val FollowListsViewModel.followers get() = lists.value.getValue(FollowList.Followers)

    @Test
    fun pagesFollowTheCursorUntilItIsNullAndAPersonIsShownOnce() = runTest {
        val pages = mapOf(null to shown("ada", "bayo", cursor = "c2"), "c2" to shown("bayo", "chidi", cursor = "c3"), "c3" to shown("dayo"))
        val asked = mutableListOf<String?>()
        val vm = viewModel { _, cursor -> asked += cursor; pages.getValue(cursor) }

        vm.loadMore(FollowList.Followers)
        vm.loadMore(FollowList.Followers)
        // The last page had no cursor: there is nothing more to ask for.
        vm.loadMore(FollowList.Followers)

        assertEquals(listOf(null, "c2", "c3"), asked)
        assertEquals(listOf("ada", "bayo", "chidi", "dayo"), vm.followers.members.map { it.handle })
        assertNull(vm.followers.cursor)
        assertTrue(vm.followers.loaded)
    }

    @Test
    fun aFailedPageKeepsThePeopleShownAndTryAgainAsksForItAgain() = runTest {
        var fail = true
        val asked = mutableListOf<String?>()
        val vm = viewModel { _, cursor ->
            asked += cursor
            when {
                cursor == null -> shown("ada", cursor = "c2")
                fail -> error("offline")
                else -> shown("bayo")
            }
        }

        vm.loadMore(FollowList.Followers)
        assertTrue(vm.followers.failed)
        assertEquals(listOf("ada"), vm.followers.members.map { it.handle })
        // Scrolling on does not ask again while it has failed; Try again does.
        vm.loadMore(FollowList.Followers)
        fail = false
        vm.retry(FollowList.Followers)

        assertEquals(listOf(null, "c2", "c2"), asked)
        assertFalse(vm.followers.failed)
        assertEquals(listOf("ada", "bayo"), vm.followers.members.map { it.handle })
    }

    @Test
    fun aFailedFirstPageCanBeTriedAgain() = runTest {
        var fail = true
        val vm = viewModel { _, _ -> if (fail) error("offline") else shown("ada") }
        assertTrue(vm.followers.failed)
        assertFalse(vm.followers.loaded)

        fail = false
        vm.retry(FollowList.Followers)

        assertEquals(listOf("ada"), vm.followers.members.map { it.handle })
    }

    @Test
    fun eachTabLoadsWhenItIsFirstShownAndOnlyThen() = runTest {
        val asked = mutableListOf<FollowList>()
        val vm = viewModel(first = FollowList.Following) { list, _ -> asked += list; shown("ada") }

        vm.select(FollowList.Known)
        vm.select(FollowList.Following)

        assertEquals(FollowList.Following, vm.selected.value)
        assertEquals(listOf(FollowList.Following, FollowList.Known), asked)
        assertFalse(vm.followers.loaded)
    }

    @Test
    fun aHiddenListOrAMissingMemberSaysSo() = runTest {
        val vm = viewModel { list, _ ->
            when (list) {
                FollowList.Followers -> FollowListAnswer.Hidden(ListHidden.Blocked)
                FollowList.Following -> FollowListAnswer.Hidden(ListHidden.OnlyTheirs)
                FollowList.Known -> FollowListAnswer.Missing
            }
        }
        vm.select(FollowList.Following)
        vm.select(FollowList.Known)

        val lists = vm.lists.value
        assertEquals(ListHidden.Blocked, lists.getValue(FollowList.Followers).hidden)
        assertEquals(ListHidden.OnlyTheirs, lists.getValue(FollowList.Following).hidden)
        assertTrue(lists.getValue(FollowList.Known).missing)
        assertTrue(lists.values.all { it.loaded && it.members.isEmpty() && !it.failed })
    }

    @Test
    fun followingChangesTheButtonAtOnceInEveryList() = runTest {
        val answer = CompletableDeferred<Unit>()
        val calls = mutableListOf<Pair<String, Boolean>>()
        val vm = viewModel(setFollow = { handle, on -> calls += handle to on; answer.await() }) { _, _ -> shown("ada", "bayo") }
        vm.select(FollowList.Following)

        vm.toggleFollow("bayo")

        // Before the API has answered.
        for (list in listOf(FollowList.Followers, FollowList.Following)) {
            assertEquals(listOf(false, true), vm.lists.value.getValue(list).members.map { it.viewerFollows })
        }
        // A second tap waits for the first, as on the web.
        vm.toggleFollow("bayo")
        assertEquals(listOf("bayo" to true), calls)

        answer.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(false, true), vm.followers.members.map { it.viewerFollows })
        assertTrue(said.isEmpty())

        vm.toggleFollow("bayo")
        assertEquals(listOf("bayo" to true, "bayo" to false), calls)
        assertEquals(listOf(false, false), vm.followers.members.map { it.viewerFollows })
    }

    @Test
    fun aFollowThatFailsChangesBackAndSaysSo() = runTest {
        val vm = viewModel(setFollow = { _, _ -> error("offline") }) { _, _ -> FollowListAnswer.Shown(FollowListPage(listOf(person("ada", follows = true)))) }

        vm.toggleFollow("ada")

        assertTrue(vm.followers.members.single().viewerFollows)
        assertEquals(listOf("That did not go through."), said)
    }

    @Test
    fun aFollowTheApiRefusesByNameSaysItsReason() = runTest {
        val vm = viewModel(setFollow = { _, _ -> throw ApiException(403, "follow_not_allowed", "You cannot follow this member.") }) { _, _ -> shown("ada") }

        vm.toggleFollow("ada")

        assertFalse(vm.followers.members.single().viewerFollows)
        assertEquals(listOf("You cannot follow this member."), said)
    }

    @Test
    fun aPullLoadsTheFirstPageAgainInPlaceOfTheList() = runTest {
        var pulled = false
        val vm = viewModel { _, cursor ->
            when {
                cursor != null -> shown("dayo")
                pulled -> shown("chidi", "ada", cursor = "d2")
                else -> shown("ada", "bayo", cursor = "c2")
            }
        }
        vm.loadMore(FollowList.Followers)
        assertEquals(listOf("ada", "bayo", "dayo"), vm.followers.members.map { it.handle })

        pulled = true
        vm.reload(FollowList.Followers)

        assertEquals(listOf("chidi", "ada"), vm.followers.members.map { it.handle })
        assertEquals("d2", vm.followers.cursor)
    }

    @Test
    fun aPullThatFailsKeepsThePeopleShown() = runTest {
        var offline = false
        val vm = viewModel { _, _ -> if (offline) error("offline") else shown("ada") }

        offline = true
        assertFailsWith<IllegalStateException> { vm.reload(FollowList.Followers) }

        assertEquals(listOf("ada"), vm.followers.members.map { it.handle })
        assertFalse(vm.followers.loading)
    }

    @Test
    fun theWordsForAnEmptyListAreAboutYouOrAboutThem() {
        assertEquals("You have no followers yet" to "When someone follows you, they show here.", emptyListWords(FollowList.Followers, "ada", isSelf = true))
        assertEquals("@ada is not following anyone yet" to "When they follow someone, that person shows here.", emptyListWords(FollowList.Following, "ada", isSelf = false))
        assertEquals(listOf(FollowList.Followers, FollowList.Following), tabsFor(isSelf = true))
        assertEquals(listOf(FollowList.Known, FollowList.Followers, FollowList.Following), tabsFor(isSelf = false))
    }
}

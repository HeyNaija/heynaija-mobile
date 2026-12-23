package ng.heynaija.app.schools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.FINDABLE_ONLY_ME
import ng.heynaija.app.api.PEOPLE_PAGE_SIZE
import ng.heynaija.app.api.PeopleList
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.RELOAD_FAILED
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar

// One list of people at one of your schools, a page at a time (the web's
// /schools/<slug>/people/<list>, ADR 0051), paged as a profile's follow lists are.

data class SchoolPeopleState(
    val school: SchoolPage? = null,
    val people: SchoolListState,
    /** The first page has arrived. */
    val loaded: Boolean = false,
    /** A page is on its way. */
    val loading: Boolean = false,
    /** The last page asked for did not come. */
    val failed: Boolean = false,
    val closed: String? = null,
    val missing: Boolean = false,
    val justHid: String? = null,
    val shown: Boolean = false,
    val hiding: Set<String> = emptySet(),
    val working: Boolean = false,
)

class SchoolPeopleViewModel(private val app: AppState, private val slug: String, private val list: PeopleList) : ViewModel() {
    private val _state = MutableStateFlow(SchoolPeopleState(people = SchoolListState(list)))
    val state: StateFlow<SchoolPeopleState> = _state.asStateFlow()

    /** Where the list is scrolled to: kept here, so a profile opened from it comes back to the same place. */
    val scroll = LazyListState()

    private var job: Job? = null
    private val following = mutableSetOf<String>()

    init { load() }

    /** The school and the list's first page, or the next page once the first is in. */
    fun load() {
        if (job?.isActive == true) return
        _state.update { it.copy(loading = true, failed = false) }
        job = viewModelScope.launch {
            try {
                if (_state.value.loaded) more() else first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when {
                    schoolMissing(e) -> _state.update { it.copy(missing = true, loading = false) }
                    schoolsClosed(e) -> _state.update { it.copy(closed = closedWords(e), loading = false) }
                    else -> _state.update { it.copy(failed = true, loading = false) }
                }
            }
        }
    }

    /** A pull: the school and the first page again, in place of what is shown. It throws if that fails. */
    suspend fun reload() {
        job?.cancel()
        try {
            first()
        } catch (e: Exception) {
            _state.update { it.copy(loading = false) }
            throw e
        }
    }

    private suspend fun first() {
        val school = app.api.school(slug)
        val mine = school.mine
        // Not yours, Only me, or a list you do not get: the school's page says why.
        if (school.mergedInto != null || mine == null || mine.findable == FINDABLE_ONLY_ME || list !in peopleListsFor(mine.leftEarly, mine.findable, mine.setYear)) {
            app.navigator.replace(Route.School(school.mergedInto ?: school.slug))
            return
        }
        val people = schoolListAnswer(list) { app.api.schoolPeople(school.slug, list, PEOPLE_PAGE_SIZE) }
        if (people.refused) {
            app.navigator.replace(Route.School(school.slug))
            return
        }
        _state.update { it.copy(school = school, people = people, loaded = true, loading = false, failed = false) }
    }

    private suspend fun more() {
        val people = _state.value.people
        val cursor = people.cursor
        if (cursor == null) {
            _state.update { it.copy(loading = false) }
            return
        }
        val page = app.api.schoolPeople(slug, list, PEOPLE_PAGE_SIZE, cursor)
        _state.update {
            it.copy(
                // A hide or a follow while the reader scrolled can move someone: never show them twice.
                people = it.people.copy(members = (it.people.members + page.members).distinctBy { p -> p.handle }, cursor = page.cursor),
                loading = false,
            )
        }
    }

    /** "Try again" after the API was busy: the first page again. */
    fun again() {
        viewModelScope.launch {
            try {
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.say(RELOAD_FAILED)
            }
        }
    }

    /** The next page, unless one is on its way, the last one failed, or there is none. */
    fun loadMore() {
        val s = _state.value
        if (s.loaded && !s.failed && !s.people.busy && s.people.cursor != null) load()
    }

    fun toggleFollow(handle: String) {
        if (handle in following) return
        val person = _state.value.people.members.firstOrNull { it.handle == handle } ?: return
        val on = !person.viewerFollows
        following += handle
        mark(handle, on)
        app.scope.launch {
            try {
                app.api.setFollow(handle, on)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mark(handle, !on)
                app.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                following -= handle
            }
        }
    }

    private fun mark(handle: String, on: Boolean) = _state.update { s ->
        s.copy(people = s.people.copy(members = s.people.members.map { if (it.handle == handle) it.copy(viewerFollows = on) else it }))
    }

    /** "I don't know this person": off the list at once, with Undo. Nobody is told. */
    fun hide(handle: String) {
        if (handle in _state.value.hiding) return
        _state.update { it.copy(hiding = it.hiding + handle) }
        app.scope.launch {
            try {
                try {
                    app.api.hideSchoolPerson(slug, handle)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                }
                _state.update { s ->
                    s.copy(
                        justHid = handle,
                        shown = false,
                        people = s.people.copy(members = s.people.members.filter { it.handle != handle }, total = s.people.total?.let { (it - 1).coerceAtLeast(0) }),
                        // The hidden count under the notices.
                        school = s.school?.let { school -> school.copy(mine = school.mine?.let { it.copy(hidden = it.hidden + 1) }) },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                _state.update { it.copy(hiding = it.hiding - handle) }
            }
        }
    }

    fun undo() { show(_state.value.justHid ?: return) }

    fun showAll() = show(null)

    /** Shows [handle] again, or everyone you hid here; the list starts again from the top, where they may be. */
    private fun show(handle: String?) {
        if (_state.value.working) return
        _state.update { it.copy(working = true) }
        app.scope.launch {
            try {
                try {
                    app.api.showSchoolPeople(slug, handle)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                }
                _state.update { it.copy(justHid = null, shown = true) }
                viewModelScope.launch { runCatching { reload() } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }
}

/** Ask for the next page this many people before the end, so scrolling rarely waits. */
private const val PREFETCH = 5

@Composable
fun SchoolPeopleScreen(route: Route.SchoolPeople) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "school-people-${route.slug}-${route.list.key}") { SchoolPeopleViewModel(app, route.slug, route.list) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val school = state.school
    val mine = school?.mine
    Column(Modifier.fillMaxSize()) {
        TopBar(null, onBack = { app.navigator.pop() }, content = {
            val colors = HeyNaija.colors
            Column {
                Text(
                    if (mine != null) peopleListTitle(route.list, setsNamed(mine)) else "Find your set",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (school != null) Text(school.name, style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        })
        when {
            state.missing -> Problem("This school does not exist.", onRetry = null)
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            !state.loaded && state.failed -> Problem("This list could not be loaded. Check your connection and try again.", viewModel::load)
            school == null || mine == null -> Loading()
            else -> PeopleList(school, setsNamed(mine), mine.hidden, state, viewModel)
        }
    }
}

@Composable
private fun PeopleList(school: SchoolPage, sets: List<Int>, hidden: Int, state: SchoolPeopleState, viewModel: SchoolPeopleViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val scroll = viewModel.scroll
    val people = state.people
    LaunchedEffect(scroll) {
        snapshotFlow {
            val info = scroll.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            (last >= info.totalItemsCount - PREFETCH) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (nearEnd, _) -> if (nearEnd) viewModel.loadMore() }
    }
    PullToRefresh({ viewModel.reload() }) {
        LazyColumn(
            state = scroll,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "intro") {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${peopleListHint(people.list, sets)} You and they see each other, or neither does.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    HiddenNotices(hidden, state.justHid, state.shown, state.working, viewModel::undo, viewModel::showAll)
                    if (!people.busy) people.total?.let { Text(totalText(it), style = MaterialTheme.typography.bodyMedium, color = colors.muted) }
                }
            }
            when {
                people.busy -> item(key = "busy") {
                    Card {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(LISTS_BUSY, style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton("Try again", viewModel::again)
                        }
                    }
                }
                people.members.isEmpty() -> item(key = "empty") {
                    Card { Box(Modifier.padding(16.dp)) { Hint(emptyPeopleText(people.list, sets)) } }
                }
                else -> items(people.members, key = { it.handle }, contentType = { "person" }) { person ->
                    Card {
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                            SchoolPersonRow(
                                person,
                                person.handle in state.hiding,
                                onOpen = { app.navigator.push(Route.Profile(person.handle)) },
                                onFollow = { viewModel.toggleFollow(person.handle) },
                                onHide = { viewModel.hide(person.handle) },
                            )
                        }
                    }
                }
            }
            item(key = "footer") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    when {
                        state.failed -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "More people could not be loaded. Check your connection and try again.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton("Try again", viewModel::load)
                        }
                        state.loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }
            }
        }
    }
}

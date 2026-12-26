package ng.heynaija.app.circles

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.CircleAnswer
import ng.heynaija.app.api.CircleRefusal
import ng.heynaija.app.api.SchoolPerson
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.reasonOf
import ng.heynaija.app.schools.FIND_YOUR_SET_NOT_OPEN
import ng.heynaija.app.schools.HiddenNotices
import ng.heynaija.app.schools.Hint
import ng.heynaija.app.schools.Note
import ng.heynaija.app.schools.SchoolPersonRow
import ng.heynaija.app.schools.grouped
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar

// A circle's people (the web's /circles/<id>/people, ADR 0053), the newest to add the
// school first, a page at a time, each with Follow and "I don't know this person",
// which hides them from the member's lists at the circle's school.

data class CirclePeopleState(
    val circle: Circle? = null,
    val people: List<SchoolPerson> = emptyList(),
    /** Where the next page starts; null once the last page is in. */
    val cursor: String? = null,
    /** How many others are in it; the first page brings it. */
    val total: Int? = null,
    /** The first page has arrived (or the circle, for one the member left). */
    val loaded: Boolean = false,
    /** A page is on its way. */
    val loading: Boolean = false,
    /** The last page asked for did not come. */
    val failed: Boolean = false,
    val refused: CircleRefusal? = null,
    /** Find your set is not open to the member. */
    val notOpen: Boolean = false,
    /** "I don't know this person" was just used on them: the screen offers Undo. */
    val justHid: String? = null,
    /** Someone hidden shows again. */
    val shown: Boolean = false,
    val hiding: Set<String> = emptySet(),
    /** An Undo is on its way. */
    val working: Boolean = false,
    /** Join again is on its way. */
    val joining: Boolean = false,
    /** What Join again did. */
    val done: CircleDone? = null,
)

class CirclePeopleViewModel(private val id: String, private val calls: CircleCalls) : ViewModel() {
    private val _state = MutableStateFlow(CirclePeopleState())
    val state: StateFlow<CirclePeopleState> = _state.asStateFlow()

    /** Where the list is scrolled to: kept here, so a profile opened from it comes back to the same place. */
    val scroll = LazyListState()

    private var job: Job? = null

    /** People whose follow is on its way. */
    private val following = mutableSetOf<String>()

    init { load() }

    /** The circle and the first page, or the next page once the first is in. */
    fun load() {
        if (job?.isActive == true) return
        _state.update { it.copy(loading = true, failed = false) }
        job = viewModelScope.launch {
            try {
                if (_state.value.loaded && _state.value.circle?.joined == true) more() else first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (circlesNotOpen(e)) _state.update { it.copy(notOpen = true, loading = false) }
                else _state.update { it.copy(failed = true, loading = false) }
            }
        }
    }

    /** A pull: the circle and the first page again, in place of what is shown. It throws if that fails. */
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
        val (circle, page) = coroutineScope {
            val page = async { calls.people(id, null) }
            calls.circle(id) to page.await()
        }
        when {
            circle is CircleAnswer.Refused -> _state.update { it.copy(refused = circle.refusal, loading = false, failed = false, notOpen = false) }
            circle is CircleAnswer.Shown && !circle.value.joined ->
                _state.update { it.copy(circle = circle.value, refused = null, people = emptyList(), cursor = null, total = null, loaded = true, loading = false, failed = false) }
            circle is CircleAnswer.Shown -> when (page) {
                is CircleAnswer.Shown -> _state.update {
                    it.copy(
                        circle = circle.value,
                        refused = null,
                        people = page.value.members,
                        cursor = page.value.cursor,
                        total = page.value.total,
                        loaded = true,
                        loading = false,
                        failed = false,
                        notOpen = false,
                    )
                }
                is CircleAnswer.Refused -> refusedPeople(circle.value, page.refusal)
            }
        }
    }

    private suspend fun more() {
        val cursor = _state.value.cursor
        if (cursor == null) {
            _state.update { it.copy(loading = false) }
            return
        }
        when (val page = calls.people(id, cursor)) {
            is CircleAnswer.Shown -> _state.update {
                // A hide or a follow while the reader scrolled can move someone: never show them twice.
                it.copy(people = (it.people + page.value.members).distinctBy { p -> p.handle }, cursor = page.value.cursor, loading = false)
            }
            is CircleAnswer.Refused -> refusedPeople(_state.value.circle, page.refusal)
        }
    }

    /** The people were refused: left on another screen, or out of it after a change of years. */
    private fun refusedPeople(circle: Circle?, refusal: CircleRefusal) = _state.update {
        if (refusal == CircleRefusal.LeftCircle && circle != null) {
            it.copy(circle = circle.copy(joined = false), people = emptyList(), cursor = null, total = null, loaded = true, loading = false)
        } else {
            it.copy(refused = refusal, loading = false)
        }
    }

    /** The next page, unless one is on its way, the last one failed, or there is none. */
    fun loadMore() {
        val s = _state.value
        if (s.loaded && !s.failed && s.cursor != null && s.circle?.joined == true) load()
    }

    fun toggleFollow(handle: String) {
        if (handle in following) return
        val person = _state.value.people.firstOrNull { it.handle == handle } ?: return
        val on = !person.viewerFollows
        following += handle
        mark(handle, on)
        calls.scope.launch {
            try {
                calls.setFollow(handle, on)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mark(handle, !on)
                calls.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                following -= handle
            }
        }
    }

    private fun mark(handle: String, on: Boolean) = _state.update { s ->
        s.copy(people = s.people.map { if (it.handle == handle) it.copy(viewerFollows = on) else it })
    }

    /** "I don't know this person": off the list at once, and off the member's lists at the circle's school, with Undo. Nobody is told. */
    fun hide(handle: String) {
        val slug = _state.value.circle?.school?.slug ?: return
        if (handle in _state.value.hiding) return
        _state.update { it.copy(hiding = it.hiding + handle) }
        calls.scope.launch {
            try {
                try {
                    calls.hide(slug, handle)
                } catch (e: ApiException) {
                    // 404: not in the member's lists there now: the same as done.
                    if (e.status != 404) throw e
                }
                _state.update { s ->
                    s.copy(
                        justHid = handle,
                        shown = false,
                        people = s.people.filter { it.handle != handle },
                        total = s.total?.let { (it - 1).coerceAtLeast(0) },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                calls.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                _state.update { it.copy(hiding = it.hiding - handle) }
            }
        }
    }

    /** Undo after a hide: they show again, and the list starts again from the top, where they may be. */
    fun undo() {
        val handle = _state.value.justHid ?: return
        val slug = _state.value.circle?.school?.slug ?: return
        if (_state.value.working) return
        _state.update { it.copy(working = true) }
        calls.scope.launch {
            try {
                try {
                    calls.show(slug, handle)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                }
                _state.update { it.copy(justHid = null, shown = true) }
                viewModelScope.launch { quietly { reload() } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                calls.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }

    /** Join again, from the panel a member who left sees; then the people. */
    fun join() {
        if (_state.value.joining) return
        _state.update { it.copy(joining = true, done = null) }
        calls.scope.launch {
            try {
                calls.join(id)
                _state.update { it.copy(done = CircleDone.Joined) }
                quietly { reload() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(done = circleDoneOf(e)) }
            } finally {
                _state.update { it.copy(joining = false) }
            }
        }
    }
}

/** Ask for the next page this many people before the end, so scrolling rarely waits. */
private const val PREFETCH = 5

@Composable
fun CirclePeopleScreen(id: String) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "circle-people-$id") { CirclePeopleViewModel(id, app.circleCalls()) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val circle = state.circle
    val refused = state.refused
    Column(Modifier.fillMaxSize()) {
        TopBar(null, onBack = { app.navigator.pop() }, content = {
            val colors = HeyNaija.colors
            Column {
                Text("People", style = MaterialTheme.typography.titleLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (circle != null && refused == null) {
                    // The set first: a narrow screen cuts the school's name, not which circle it is.
                    Text(circlePeopleSubtitle(circle), style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        })
        when {
            state.notOpen -> Problem(FIND_YOUR_SET_NOT_OPEN, onRetry = null)
            refused != null -> Closed { RefusedPanel(refused, joining = state.joining, onJoin = viewModel::join) }
            circle == null && state.failed -> Problem("The people in this circle could not be loaded. Check your connection and try again.", viewModel::load)
            circle == null || !state.loaded -> Loading()
            !circle.joined -> Closed {
                state.done?.let { Note(it.text) }
                RefusedPanel(CircleRefusal.LeftCircle, joining = state.joining, onJoin = viewModel::join)
            }
            else -> People(circle, state, viewModel)
        }
    }
}

/** A circle the member cannot see the people of: what the panel says, in a scrolling column. */
@Composable
private fun Closed(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(ListGutter),
    ) { content() }
}

/** "No one else yet", "1 other person", "12 other people", as the web says it. */
internal fun circleOthersText(total: Int): String = when (total) {
    0 -> "No one else yet"
    1 -> "1 other person"
    else -> "${grouped(total)} other people"
}

@Composable
private fun People(circle: Circle, state: CirclePeopleState, viewModel: CirclePeopleViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val scroll = viewModel.scroll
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
                    state.done?.takeIf { it == CircleDone.Joined }?.let { Note(it.text) }
                    // No count of the people hidden here: a circle does not know it, so no "Show them all again".
                    HiddenNotices(0, state.justHid, state.shown, state.working, viewModel::undo, onShowAll = {})
                    state.total?.let { Text(circleOthersText(it), style = MaterialTheme.typography.bodyMedium, color = colors.muted) }
                    Hint("“I don’t know this person” hides someone from your lists at ${circle.school.name}, here included. Nobody is told.")
                }
            }
            if (state.people.isEmpty()) {
                item(key = "empty") {
                    Card { Box(Modifier.padding(16.dp)) { Hint(circleAloneText(circle)) } }
                }
            } else {
                items(state.people, key = { it.handle }, contentType = { "person" }) { person ->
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

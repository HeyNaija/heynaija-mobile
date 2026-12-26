package ng.heynaija.app.circles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.CircleRefusal
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.WholeTabBarAtTop
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.schools.EmptyState
import ng.heynaija.app.schools.FIND_YOUR_SET_NOT_OPEN
import ng.heynaija.app.schools.Note
import ng.heynaija.app.schools.Panel
import ng.heynaija.app.schools.PanelTitle
import ng.heynaija.app.schools.TextAction
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.ui.rememberNow
import ng.heynaija.app.ui.timeAgo

// Your circles (the web's /circles, ADR 0053): every circle the member's schools put
// them in, newest post first, and the ones they left, each with Join again.

data class CirclesState(
    /** Null until the first answer. */
    val circles: SortedCircles? = null,
    val failed: Boolean = false,
    /** Find your set is not open to the member. */
    val notOpen: Boolean = false,
    /** Circles are not for them (under 18). */
    val refused: CircleRefusal? = null,
    /** What the last Join again did, and how many times a note was given, so the same one twice still shows. */
    val done: CircleDone? = null,
    val notes: Int = 0,
    /** Circles whose Join again is on its way. */
    val joining: Set<String> = emptySet(),
)

class CirclesViewModel(private val calls: CircleCalls) : ViewModel() {
    private val _state = MutableStateFlow(CirclesState())
    val state: StateFlow<CirclesState> = _state.asStateFlow()

    /** Where the list is scrolled to, kept while a circle is open on top of it. */
    val scroll = LazyListState()

    private var seen = false
    private var noticed = 0

    /** True the first time note number [notes] is drawn, so the list goes up to it then, and not again on the way back. */
    fun newNote(notes: Int): Boolean {
        if (notes <= noticed) return false
        noticed = notes
        return true
    }

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                read()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when {
                    circlesNotOpen(e) -> _state.update { it.copy(notOpen = true) }
                    circleRefusalOf(e) != null -> _state.update { it.copy(refused = circleRefusalOf(e)) }
                    else -> _state.update { it.copy(failed = true) }
                }
            }
        }
    }

    /** A pull: the list again. It throws if that fails, and what is shown stays. */
    suspend fun reload() = read()

    private suspend fun read() {
        val circles = sortCircles(calls.circles())
        _state.update { it.copy(circles = circles, failed = false, notOpen = false, refused = null) }
    }

    /**
     * Each time the screen shows: after the first, the list again, quietly, so leaving or
     * joining on a circle's own screen shows here.
     */
    fun shown() {
        if (!seen) {
            seen = true
            return
        }
        if (_state.value.circles == null) return
        viewModelScope.launch { quietly { read() } }
    }

    /** Join again: back in the list of circles at once, then the list again for its counts. */
    fun join(circle: Circle) {
        if (circle.id in _state.value.joining) return
        _state.update { it.copy(joining = it.joining + circle.id) }
        calls.scope.launch {
            try {
                calls.join(circle.id)
                _state.update { s ->
                    val all = s.circles?.let { it.joined + it.left }.orEmpty()
                        .map { if (it.id == circle.id) it.copy(joined = true, members = it.members + 1) else it }
                    s.copy(circles = sortCircles(all), done = CircleDone.Joined, notes = s.notes + 1)
                }
                quietly { read() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(done = circleDoneOf(e), notes = it.notes + 1) }
            } finally {
                _state.update { it.copy(joining = it.joining - circle.id) }
            }
        }
    }
}

/** [block], with any failure but a cancellation let go: what is shown stays. */
internal suspend fun quietly(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // What is shown stays; the next pull says when the connection is down.
    }
}

@Composable
fun CirclesScreen() {
    val app = LocalApp.current
    val viewModel = viewModel(key = "circles") { CirclesViewModel(app.circleCalls()) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.shown() }
    val circles = state.circles
    val refused = state.refused
    Column(Modifier.fillMaxSize()) {
        TopBar("Your circles", onBack = { app.navigator.pop() })
        when {
            state.notOpen -> Problem(FIND_YOUR_SET_NOT_OPEN, onRetry = null)
            refused != null -> Column(Modifier.padding(ListGutter)) { RefusedPanel(refused, joining = false, onJoin = {}) }
            circles == null && state.failed -> Problem("Your circles could not be loaded. Check your connection and try again.", viewModel::load)
            circles == null -> Loading()
            else -> PullToRefresh({ viewModel.reload() }) { CircleLists(circles, state, viewModel) }
        }
    }
}

@Composable
private fun CircleLists(circles: SortedCircles, state: CirclesState, viewModel: CirclesViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val now = rememberNow()
    WholeTabBarAtTop(viewModel.scroll)
    // The note after Join again sits at the top: bring it into view.
    LaunchedEffect(state.notes) { if (viewModel.newNote(state.notes)) viewModel.scroll.animateScrollToItem(0) }
    LazyColumn(
        state = viewModel.scroll,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(ListGutter),
    ) {
        item(key = "intro") {
            Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(ListGutter)) {
                Text(
                    "A circle is a private place for the people from one of your schools: your set, the class you were in, and everyone from the school. Only the people in a circle see what is posted there.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                state.done?.let { Note(it.text) }
            }
        }
        item(key = "joined") {
            if (circles.joined.isNotEmpty()) {
                Panel {
                    // Every circle comes from a school, so another school is how to get more (ADR 0055 in the web repository).
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f)) { PanelTitle("Circles you’re in") }
                        TextAction("Add another school", {
                            app.schoolChanges.openAtSearch()
                            app.navigator.push(Route.Schools)
                        })
                    }
                    Column {
                        circles.joined.forEachIndexed { i, circle ->
                            if (i > 0) HorizontalDivider(color = colors.line)
                            CircleRow(circle, now) { app.navigator.push(Route.Circle(circle.id)) }
                        }
                    }
                }
            } else {
                Panel {
                    EmptyState(
                        Icons.Lock,
                        if (circles.left.isNotEmpty()) "You’re not in any circles now" else "No circles yet",
                        "Add a school with your years, and choose who can find you there. My years puts you in your set’s circle; Anyone from this school also puts you in the circle for all its years.",
                    ) {
                        PrimaryButton("Find your set", { app.navigator.push(Route.Schools) })
                    }
                }
            }
        }
        if (circles.left.isNotEmpty()) {
            item(key = "left") {
                Panel {
                    PanelTitle("Circles you left")
                    Column {
                        circles.left.forEachIndexed { i, circle ->
                            if (i > 0) HorizontalDivider(color = colors.line)
                            LeftRow(circle, circle.id in state.joining) { viewModel.join(circle) }
                        }
                    }
                }
            }
        }
    }
}

/** One circle the member is in: the lock, its name, how many, the last post, and whether it is in Following. The whole row opens it. */
@Composable
private fun CircleRow(circle: Circle, now: Instant, onOpen: () -> Unit) {
    val colors = HeyNaija.colors
    val last = circle.lastPostAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val details = buildList {
        add(circleMembersText(circle.members))
        add(if (last != null) "Last post ${timeAgo(last, now)}" else "Nothing posted yet")
        if (!circle.inFollowing) add("Not in your Following feed")
    }.joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(Radii.control)
            .clickable(onClickLabel = "Open the circle", onClick = onOpen)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleMark(38.dp, small = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                circle.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(details, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}

/** One circle the member left: its name, and Join again under it, so a long name keeps the row's width. */
@Composable
private fun LeftRow(circle: Circle, joining: Boolean, onJoin: () -> Unit) {
    val colors = HeyNaija.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        CircleMark(38.dp, small = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(circle.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.ink)
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                if (joining) "Joining…" else "Join again",
                onJoin,
                Modifier.semantics { contentDescription = if (joining) "Joining ${circle.name}" else "Join again: ${circle.name}" },
                enabled = !joining,
            )
        }
    }
}

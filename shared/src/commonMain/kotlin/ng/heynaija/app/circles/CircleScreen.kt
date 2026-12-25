package ng.heynaija.app.circles

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.CIRCLE_SET
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.CircleAnswer
import ng.heynaija.app.api.CircleRefusal
import ng.heynaija.app.api.FeedPage
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.posts.PostList
import ng.heynaija.app.posts.PostListViewModel
import ng.heynaija.app.schools.FIND_YOUR_SET_NOT_OPEN
import ng.heynaija.app.schools.Note
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Confirm
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PostButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.ui.postButtonRoom

// A circle's screen (the web's /circles/<id>, ADR 0053): its short name with the school
// under it, who can see what is posted there, People, Show in my Following feed and
// Leave this circle, then its posts, with a Post button. Someone who left sees only
// Join again; someone not in it, why, and never its posts.

data class CircleScreenState(
    val circle: Circle? = null,
    /** Why the API will not show the circle. */
    val refused: CircleRefusal? = null,
    /** Find your set is not open to the member. */
    val notOpen: Boolean = false,
    val failed: Boolean = false,
    /** What the last action did, and how many notes were given, so the same one twice still shows. */
    val done: CircleDone? = null,
    val notes: Int = 0,
    /** Leave or Join again is on its way. */
    val working: Boolean = false,
    /** The Following switch's change is on its way. */
    val switching: Boolean = false,
    /** Goes up each time the member is back in the circle, so its posts are read afresh. */
    val joins: Int = 0,
) {
    /** The note to show: none about leaving while the Join again panel says so already. */
    val note: CircleDone?
        get() = done?.takeIf { circle?.joined == true || it == CircleDone.Busy || it == CircleDone.Failed }
}

class CircleViewModel(private val id: String, private val calls: CircleCalls) : ViewModel() {
    private val _state = MutableStateFlow(CircleScreenState())
    val state: StateFlow<CircleScreenState> = _state.asStateFlow()

    private var seen = false

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                read()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (circlesNotOpen(e)) _state.update { it.copy(notOpen = true) } else _state.update { it.copy(failed = true) }
            }
        }
    }

    /** With a pull on the posts, or when the screen shows again: the header's counts and choices again. A failure keeps what is shown. */
    fun refresh() {
        viewModelScope.launch { quietly { read() } }
    }

    /** A pull where there are no posts to pull (left, or refused): the circle again. It throws if that fails. */
    suspend fun refreshNow() = read()

    private var noticed = 0

    /** True the first time note number [notes] is drawn, so it comes into view then, and not again on the way back to the screen. */
    fun newNote(notes: Int): Boolean {
        if (notes <= noticed) return false
        noticed = notes
        return true
    }

    /** Each time the screen shows: after the first, the circle again, so Join again on its People screen shows here. */
    fun shown() {
        if (!seen) {
            seen = true
            return
        }
        if (_state.value.circle != null || _state.value.refused != null) refresh()
    }

    private suspend fun read() {
        when (val answer = calls.circle(id)) {
            is CircleAnswer.Shown -> show(answer.value)
            is CircleAnswer.Refused -> _state.update { it.copy(refused = answer.refusal, notOpen = false, failed = false) }
        }
    }

    /** Shows [circle]; back in it after being out, its posts are read afresh. */
    private fun show(circle: Circle) = _state.update { s ->
        val back = circle.joined && (s.circle?.joined == false || s.refused == CircleRefusal.LeftCircle)
        s.copy(circle = circle, refused = null, notOpen = false, failed = false, joins = if (back) s.joins + 1 else s.joins)
    }

    /** The posts were refused after the circle was shown: left on another screen, or taken out by a change of years. */
    fun postsRefused(refusal: CircleRefusal) {
        _state.update { s ->
            val circle = s.circle
            if (refusal == CircleRefusal.LeftCircle && circle != null) s.copy(circle = circle.copy(joined = false)) else s.copy(refused = refusal)
        }
    }

    private fun note(done: CircleDone) = _state.update { it.copy(done = done, notes = it.notes + 1) }

    /** Show in my Following feed: changed at once, and put back if the API says no. */
    fun setFollowing(on: Boolean) {
        val circle = _state.value.circle ?: return
        if (_state.value.switching || !circle.joined || circle.inFollowing == on) return
        _state.update { it.copy(circle = circle.copy(inFollowing = on), switching = true) }
        calls.scope.launch {
            try {
                calls.setFollowing(id, on)
                note(if (on) CircleDone.FollowingOn else CircleDone.FollowingOff)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { s -> s.copy(circle = s.circle?.copy(inFollowing = !on)) }
                note(circleDoneOf(e))
            } finally {
                _state.update { it.copy(switching = false) }
            }
        }
    }

    /** Leave this circle: its posts and people go, and only Join again is left. */
    fun leave() {
        val circle = _state.value.circle ?: return
        if (_state.value.working || !circle.joined) return
        _state.update { it.copy(working = true) }
        calls.scope.launch {
            try {
                calls.leave(id)
                // The count no longer holds the member; the circle is read again for the API's own.
                _state.update { s ->
                    s.copy(circle = s.circle?.let { it.copy(joined = false, members = (it.members - 1).coerceAtLeast(0)) }, done = CircleDone.Left, notes = s.notes + 1)
                }
                quietly { read() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note(circleDoneOf(e))
                // Taken out of it meanwhile (a change of years): the screen says so.
                if (e is ApiException && e.status == 403) quietly { read() }
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }

    /** Join again, from the panel a member who left sees. */
    fun join() {
        if (_state.value.working) return
        _state.update { it.copy(working = true) }
        calls.scope.launch {
            try {
                calls.join(id)
                _state.update { s ->
                    val circle = s.circle
                    if (circle == null) s.copy(done = CircleDone.Joined, notes = s.notes + 1)
                    else s.copy(circle = circle.copy(joined = true, members = circle.members + 1), refused = null, done = CircleDone.Joined, notes = s.notes + 1, joins = s.joins + 1)
                }
                quietly { read() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note(circleDoneOf(e))
                if (e is ApiException && e.status == 403) quietly { read() }
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }
}

@Composable
fun CircleScreen(id: String) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "circle-$id") { CircleViewModel(id, app.circleCalls()) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.shown() }
    val circle = state.circle
    val refused = state.refused
    CompositionLocalProvider(LocalOnCircle provides id) { Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(if (circle != null && refused == null) circleShortName(circle) else "Circle", onBack = { app.navigator.pop() })
            when {
                state.notOpen -> Problem(FIND_YOUR_SET_NOT_OPEN, onRetry = null)
                refused != null -> Refused(refused, state, viewModel)
                circle == null && state.failed -> Problem("This circle could not be loaded. Check your connection and try again.", viewModel::load)
                circle == null -> Loading()
                !circle.joined -> Left(circle, state, viewModel)
                else -> {
                    // Read afresh each time the member is back in the circle.
                    val posts = viewModel(key = "circle-$id-posts-${state.joins}") {
                        PostListViewModel(
                            load = { cursor ->
                                when (val answer = app.api.circlePosts(id, cursor)) {
                                    is CircleAnswer.Shown -> answer.value
                                    is CircleAnswer.Refused -> {
                                        viewModel.postsRefused(answer.refusal)
                                        FeedPage(emptyList())
                                    }
                                }
                            },
                            changes = app.changes,
                            refreshOnPost = true,
                        )
                    }
                    val posted by posts.state.collectAsStateWithLifecycle()
                    val alone = circle.members <= 1
                    PostList(
                        posts,
                        list = posts.list,
                        empty = if (alone) circleAloneText(circle) else "Nothing has been posted here yet. Start it off: a memory, an old photo, or a plan to meet up.",
                        bottomPadding = postButtonRoom(),
                        onRefresh = viewModel::refresh,
                    ) {
                        item(key = "header") {
                            Column(verticalArrangement = Arrangement.spacedBy(ListGutter)) {
                                Header(circle, state, viewModel)
                                // Alone with posts of their own: who else will join it. With none, the empty list says so.
                                if (alone && posted.posts.isNotEmpty()) Notice(circleAloneText(circle))
                            }
                        }
                    }
                }
            }
        }
        if (circle != null && circle.joined && refused == null && !state.notOpen) {
            val short = circleShortName(circle)
            PostButton("Post in $short") { app.navigator.push(Route.Compose(circle = circle)) }
        }
    } }
}

/**
 * The circle's header (the web's CircleHeader): the lock and its short name, the school
 * under it, how many are in it, who can see what is posted, and the member's choices.
 * The note after an action sits under it, and comes into view.
 */
@Composable
private fun Header(circle: Circle, state: CircleScreenState, viewModel: CircleViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    var leaving by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(ListGutter)) {
        Card {
            Box(Modifier.padding(16.dp)) {
                Title(circle, onPeople = { app.navigator.push(Route.CirclePeople(circle.id)) }) {
                    if (circle.joined) CircleMenu(circle, viewModel::setFollowing, onLeave = { if (!state.working) leaving = true })
                }
            }
        }
        DoneNote(state, viewModel)
    }
    if (leaving) {
        Confirm(
            title = "Leave this circle?",
            text = "Its posts and people will be hidden from you until you join it again.",
            action = "Leave circle",
            onConfirm = { leaving = false; viewModel.leave() },
            onDismiss = { leaving = false },
        )
    }
}

/**
 * The lock and the short name, the school under it (it opens the school), the count, and
 * the privacy line. [onPeople]: the count opens the circle's people. [menu]: the member's
 * choices, in the corner, so the circle's posts are what fills the screen.
 */
@Composable
private fun Title(circle: Circle, onPeople: (() -> Unit)? = null, menu: @Composable () -> Unit = {}) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val school = circle.school
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            CircleMark(44.dp, small = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                // The school is the line under it, so the heading is the circle's own short name.
                Text(circleShortName(circle), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                Box(
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(Radii.control)
                        .clickable(onClickLabel = "Open ${school.name}", role = Role.Button) { app.navigator.push(Route.School(school.slug)) },
                    contentAlignment = Alignment.TopStart,
                ) {
                    Text(
                        buildAnnotatedString {
                            append(if (circle.kind == CIRCLE_SET) "Everyone in the ${circle.year} set at " else "Everyone from every year at ")
                            withStyle(SpanStyle(color = colors.accentStrong, fontWeight = FontWeight.Medium)) { append(school.name) }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }
            menu()
        }
        val count = circleMembersText(circle.members, circle.joined)
        if (onPeople == null) {
            Text(count, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.ink)
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(Radii.control)
                    .clickable(onClickLabel = "See the people in this circle", role = Role.Button, onClick = onPeople),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(count, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.ink)
                Text("People", style = MaterialTheme.typography.labelLarge, color = colors.accentStrong)
                Icon(Icons.Next, null, Modifier.size(18.dp), tint = colors.accentStrong)
            }
        }
        PrivacyLine(circle)
    }
}

/** The member's choices in the circle: whether its posts are in their Following feed, and leaving it. */
@Composable
private fun CircleMenu(circle: Circle, onFollowing: (Boolean) -> Unit, onLeave: () -> Unit) {
    val colors = HeyNaija.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(44.dp).clip(Radii.control).clickable(role = Role.Button) { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Dots, "Circle options", Modifier.size(20.dp), tint = colors.muted) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Show in my Following feed") },
                modifier = Modifier.semantics { stateDescription = if (circle.inFollowing) "On" else "Off" },
                trailingIcon = { if (circle.inFollowing) Icon(Icons.Check, null, Modifier.size(18.dp), tint = colors.accentStrong) },
                onClick = { open = false; onFollowing(!circle.inFollowing) },
            )
            DropdownMenuItem(
                text = { Text("Leave this circle", color = colors.danger) },
                onClick = { open = false; onLeave() },
            )
        }
    }
}

/** What the last action did, read out as it appears and brought into view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DoneNote(state: CircleScreenState, viewModel: CircleViewModel) {
    val note = state.note ?: return
    val into = remember { BringIntoViewRequester() }
    LaunchedEffect(state.notes) { if (viewModel.newNote(state.notes)) into.bringIntoView() }
    Note(note.text, Modifier.bringIntoViewRequester(into))
}

/** After Leave this circle: the header, and only the way back in. */
@Composable
private fun Left(circle: Circle, state: CircleScreenState, viewModel: CircleViewModel) {
    PullToRefresh({ viewModel.refreshNow() }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
            verticalArrangement = Arrangement.spacedBy(ListGutter),
        ) {
            Card { Box(Modifier.padding(16.dp)) { Title(circle) } }
            DoneNote(state, viewModel)
            RefusedPanel(CircleRefusal.LeftCircle, joining = state.working, onJoin = viewModel::join)
        }
    }
}

/** A circle that is not open to the member: why, and what they can do; never its posts. */
@Composable
private fun Refused(refusal: CircleRefusal, state: CircleScreenState, viewModel: CircleViewModel) {
    PullToRefresh({ viewModel.refreshNow() }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
            verticalArrangement = Arrangement.spacedBy(ListGutter),
        ) {
            DoneNote(state, viewModel)
            RefusedPanel(refusal, joining = state.working, onJoin = viewModel::join)
        }
    }
}

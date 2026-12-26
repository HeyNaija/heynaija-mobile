package ng.heynaija.app.schools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.SchoolChange
import ng.heynaija.app.api.SchoolHistory
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.WholeTabBarAtTop
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Confirm
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.ui.rememberNow

// A school's History (the web's /schools/<slug>/history, ADR 0052): every change to
// its names, places and details, newest first, a page at a time as you scroll, with
// Yes and No while a change waits, Withdraw, Undo, and for site moderators Undo now
// and Lock. Nobody who suggested or answered a change is named, except to site
// moderators.

data class SchoolHistoryState(
    val history: SchoolHistory? = null,
    /** The school's page, for where it went if it was merged into another. */
    val school: SchoolPage? = null,
    val changes: List<SchoolChange> = emptyList(),
    /** The next page; null at the start of its history. */
    val cursor: String? = null,
    val loaded: Boolean = false,
    val failed: Boolean = false,
    val closed: String? = null,
    val missing: Boolean = false,
    /** The next page is on its way, or did not come. */
    val loadingMore: Boolean = false,
    val moreFailed: Boolean = false,
    /** What the screen says after an action: in the card of its change, when that is listed, or at the top. */
    val note: SchoolNote? = null,
    /** The change whose button is on its way. */
    val acting: String? = null,
    /** The API's words when it refused a button: the change, and the words. */
    val refusal: Pair<String, String>? = null,
    val locking: Boolean = false,
    val lockError: String? = null,
    /** Counts each time the list starts again from the top, so the screen goes back up. */
    val toTop: Int = 0,
)

class SchoolHistoryViewModel(private val app: AppState, private val slug: String) : ViewModel() {
    private val _state = MutableStateFlow(SchoolHistoryState(note = app.schoolChanges.takeNote(NoteAt.history(slug))))
    val state: StateFlow<SchoolHistoryState> = _state.asStateFlow()

    val scroll = LazyListState()

    /** A site moderator's note for Undo now, by change, and for Lock or Unlock: kept as typed. */
    val undoNotes = mutableStateMapOf<String, String>()
    var lockNote by mutableStateOf("")

    /** A school changed on another screen: the list is read again when it shows. */
    private var stale = false

    /** Which load the shown list came from, so that a page from an older one is dropped. */
    private var generation = 0

    init {
        load()
        viewModelScope.launch { app.schoolChanges.changed.collect { if (it !== this@SchoolHistoryViewModel) stale = true } }
    }

    /** Each time the screen shows: a note left for it (after Suggest a change) and what changed meanwhile. */
    fun shown() {
        val note = app.schoolChanges.takeNote(NoteAt.history(slug))
        if (note != null) _state.update { it.copy(note = note) }
        if ((note != null || stale) && _state.value.loaded) {
            stale = false
            viewModelScope.launch { runCatching { reload(toTop = note != null) } }
        }
    }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when {
                    schoolMissing(e) -> _state.update { it.copy(missing = true) }
                    schoolsClosed(e) -> _state.update { it.copy(closed = closedWords(e)) }
                    else -> _state.update { it.copy(failed = true) }
                }
            }
        }
    }

    /** The first page again, and the school. It throws if that fails, and what is shown stays. */
    suspend fun reload(toTop: Boolean = false) {
        val (history, school) = coroutineScope {
            val history = async { app.api.schoolHistory(slug) }
            val school = async {
                try {
                    app.api.school(slug)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            history.await() to school.await()
        }
        generation++
        _state.update {
            it.copy(
                history = history,
                school = school ?: it.school,
                changes = history.changes,
                cursor = history.cursor,
                loaded = true,
                failed = false,
                loadingMore = false,
                moreFailed = false,
                toTop = if (toTop) it.toTop + 1 else it.toTop,
            )
        }
    }

    /** The next page, when the list nears its end. */
    fun loadMore() {
        val current = _state.value
        val cursor = current.cursor ?: return
        if (current.loadingMore || current.moreFailed || !current.loaded) return
        val at = generation
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val page = app.api.schoolHistory(slug, cursor)
                if (at != generation) return@launch
                _state.update { s -> s.copy(changes = (s.changes + page.changes).distinctBy { it.id }, cursor = page.cursor, loadingMore = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (at == generation) _state.update { it.copy(loadingMore = false, moreFailed = true) }
            }
        }
    }

    /** "Try again" after the next page did not come. */
    fun retryMore() {
        _state.update { it.copy(moreFailed = false) }
        loadMore()
    }

    /**
     * Yes, No, Withdraw, Undo or Undo now. An answer or a withdrawal changes the card
     * where it is; an undo is a new change, at the top of the first page.
     */
    fun act(change: SchoolChange, act: ChangeAct) {
        if (_state.value.acting != null) return
        _state.update { it.copy(acting = change.id, refusal = null) }
        viewModelScope.launch {
            try {
                val after = app.api.actOnSchoolChange(change.id, act, undoNotes[change.id].orEmpty())
                app.schoolChanges.changed(from = this@SchoolHistoryViewModel)
                val note = SchoolNote(doneText(act.done, after.status), after.id)
                if (act == ChangeAct.UndoNow) undoNotes.remove(change.id)
                if (act == ChangeAct.Undo || act == ChangeAct.UndoNow) {
                    _state.update { it.copy(note = note) }
                    runCatching { reload(toTop = true) }
                } else {
                    _state.update { s -> s.copy(note = note, changes = s.changes.map { if (it.id == after.id) after else it }) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(refusal = change.id to actRefusal(e, act)) }
            } finally {
                _state.update { it.copy(acting = null) }
            }
        }
    }

    /** Site moderators: locks the school's details, or unlocks them, with the note for the record. */
    fun lock(locked: Boolean) {
        if (_state.value.locking) return
        _state.update { it.copy(locking = true, lockError = null) }
        viewModelScope.launch {
            try {
                app.api.lockSchool(slug, locked, lockNote.trim().take(NOTE_MAX))
                lockNote = ""
                app.schoolChanges.changed(from = this@SchoolHistoryViewModel)
                _state.update { it.copy(note = SchoolNote(doneText(if (locked) ChangeDone.Lock else ChangeDone.Unlock, null))) }
                runCatching { reload(toTop = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(lockError = changeRefusal(e, "Could not do that. Go back and try again.")) }
            } finally {
                _state.update { it.copy(locking = false) }
            }
        }
    }
}

/** Ask for the next page this many changes before the end. */
private const val PREFETCH = 4

@Composable
fun SchoolHistoryScreen(route: Route.SchoolHistory) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "school-history-${route.slug}") { SchoolHistoryViewModel(app, route.slug) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.shown() }
    val history = state.history
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("History", onBack = { app.navigator.pop() })
        when {
            state.missing -> Problem("This school does not exist.", onRetry = null)
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            history == null && state.failed -> Problem("This page could not be loaded. Check your connection and try again.", viewModel::load)
            history == null -> Loading()
            else -> HistoryList(history, state, viewModel)
        }
    }
}

@Composable
private fun HistoryList(history: SchoolHistory, state: SchoolHistoryState, viewModel: SchoolHistoryViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val countries = app.platform.countryNames
    val now = rememberNow()
    val scroll = viewModel.scroll
    val slug = history.school.slug
    val mergedInto = state.school?.mergedInto?.takeIf { it != slug }
    val open = history.member && !history.school.locked && mergedInto == null
    val noteHere = state.note?.changeId?.takeIf { id -> state.changes.any { it.id == id } }
    WholeTabBarAtTop(scroll)
    LaunchedEffect(state.toTop) { if (state.toTop > 0) scroll.animateScrollToItem(0) }
    LaunchedEffect(scroll) {
        snapshotFlow {
            val info = scroll.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= info.totalItemsCount - PREFETCH
        }
            .distinctUntilChanged()
            .collect { nearEnd -> if (nearEnd) viewModel.loadMore() }
    }
    PullToRefresh({ viewModel.reload() }) {
        LazyColumn(
            state = scroll,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
            verticalArrangement = Arrangement.spacedBy(ListGutter),
        ) {
            item(key = "intro") {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextAction(history.school.name, { openSchool(app, slug) }, description = "Back to ${history.school.name}")
                    Text(
                        "Every change to this school’s names, places and details, newest first. Nobody who suggested or answered a change is named.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }
            state.note?.takeIf { noteHere == null }?.let { note -> item(key = "note") { Note(note.text) } }

            item(key = "how") {
                Panel {
                    PanelTitle("How changes go live")
                    when {
                        mergedInto != null -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("This school is now part of another school.", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                            TextAction("Open the school it joined", { app.navigator.push(Route.School(mergedInto)) })
                        }
                        history.school.locked -> LockedLine("Site moderators locked this school’s details. Nobody can suggest changes or merges until they unlock it. Members can still add it to their schools.")
                        !history.member -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Add this school to your schools to answer or suggest changes.", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                            TextAction("Add it on its page", { openSchool(app, slug) })
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (rule in HOW_CHANGES_GO_LIVE) Bullet(rule)
                    }
                    if (open) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            TextAction("Suggest a change", { app.navigator.push(Route.SuggestSchoolChange(slug)) })
                            TextAction("Same school as another?", { app.navigator.push(Route.SameSchool(slug)) })
                        }
                    }
                }
            }

            if (history.moderator) item(key = "moderators") { ModeratorPanel(history.school.locked, state, viewModel) }

            item(key = "changes-title") {
                Text("Changes", Modifier.padding(horizontal = 6.dp, vertical = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            }
            if (state.changes.isEmpty()) {
                item(key = "empty") {
                    Panel { EmptyState(Icons.History, "No changes yet", "When members suggest changes to this school, they show here.") }
                }
            }
            items(state.changes, key = { it.id }, contentType = { "change" }) { change ->
                Card {
                    ChangeView(
                        change,
                        countries,
                        now,
                        onAct = { viewModel.act(change, it) },
                        modifier = Modifier.padding(16.dp),
                        moderator = history.moderator,
                        note = state.note?.text?.takeIf { noteHere == change.id },
                        busy = state.acting == change.id,
                        refusal = state.refusal?.takeIf { it.first == change.id }?.second,
                        undoNote = viewModel.undoNotes[change.id].orEmpty(),
                        onUndoNote = { viewModel.undoNotes[change.id] = it },
                    )
                }
            }
            item(key = "footer") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    when {
                        state.moreFailed -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "Older changes could not be loaded. Check your connection and try again.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton("Try again", viewModel::retryMore)
                        }
                        state.loadingMore -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        state.changes.isNotEmpty() && state.cursor == null ->
                            Text("This is the start of its history.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    }
                }
            }
        }
    }
}

/** Site moderators: Lock or Unlock the school's details, with a note for the record. Each is written to the moderation log. */
@Composable
private fun ModeratorPanel(locked: Boolean, state: SchoolHistoryState, viewModel: SchoolHistoryViewModel) {
    var confirming by remember { mutableStateOf(false) }
    Panel {
        PanelTitle(
            "For site moderators",
            (if (locked) "Unlock it to let members suggest changes again."
            else "Lock its details to stop changes and merges. Changes that are waiting lapse. Members can still add it to their schools.") +
                " Each lock, unlock and Undo now is written to the moderation log.",
        )
        Field(viewModel.lockNote, { if (it.length <= NOTE_MAX) viewModel.lockNote = it }, "Note for the record", optional = true)
        if (locked) SecondaryButton("Unlock", { viewModel.lock(false) }, enabled = !state.locking)
        else SecondaryButton("Lock", { confirming = true }, enabled = !state.locking, danger = true)
        FormError(state.lockError)
    }
    if (confirming) {
        Confirm(
            title = "Lock this school’s details?",
            text = "Nobody can suggest changes or merges until it is unlocked. Changes that are waiting lapse.",
            action = "Lock",
            onConfirm = { confirming = false; viewModel.lock(true) },
            onDismiss = { confirming = false },
        )
    }
}

/** The lock, and what it means: on a school's page, its History and Suggest a change. */
@Composable
fun LockedLine(text: String) {
    val colors = HeyNaija.colors
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Lock, contentDescription = null, Modifier.padding(top = 2.dp).size(16.dp), tint = colors.muted)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
    }
}

/** One line of a list, with a dot before it. */
@Composable
fun Bullet(text: String) {
    val colors = HeyNaija.colors
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("•", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
    }
}

/** The school's page: back to it where it is open under this screen, opened otherwise. */
fun openSchool(app: AppState, slug: String) {
    val navigator = app.navigator
    val at = navigator.stack.lastOrNull { (it.route as? Route.School)?.slug == slug }?.route
    if (at != null) navigator.returnTo(at) else navigator.push(Route.School(slug))
}

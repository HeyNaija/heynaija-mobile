package ng.heynaija.app.schools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.api.SchoolResult
import ng.heynaija.app.api.SchoolSearch
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Confirm
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar

// Same school as another? (the web's /schools/<slug>/same, ADR 0052): find the other
// school where this one is (its state in Nigeria, or its country abroad) and suggest
// that the two are one school. Members of both answer first; it lands on History.

data class SameSchoolState(
    val school: SchoolPage? = null,
    val failed: Boolean = false,
    val closed: String? = null,
    val missing: Boolean = false,
    /** The other schools found there, without this one; null before a search. */
    val found: List<SchoolResult>? = null,
    /** The search's refusal, in the API's words. */
    val refused: String? = null,
    val searching: Boolean = false,
    /** Counts each answer to a search, so the screen can bring it into view. */
    val answers: Int = 0,
    /** The school whose merge is on its way. */
    val merging: String? = null,
    /** The API's words when it refused a merge: the other school, and the words. */
    val refusal: Pair<String, String>? = null,
)

class SameSchoolViewModel(private val app: AppState, private val slug: String, q: String?) : ViewModel() {
    private val _state = MutableStateFlow(SameSchoolState())
    val state: StateFlow<SameSchoolState> = _state.asStateFlow()

    var name by mutableStateOf(q.orEmpty())

    init { load(searchFirst = q != null) }

    fun load(searchFirst: Boolean = false) {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                val school = app.api.school(slug)
                // A merged school is merged at the school it joined.
                val merged = school.mergedInto
                if (merged != null && merged != slug) {
                    if ((app.navigator.page.route as? Route.SameSchool)?.slug == slug) app.navigator.replace(Route.SameSchool(merged, name.ifBlank { null }))
                    return@launch
                }
                _state.update { it.copy(school = school) }
                if (searchFirst && school.mine != null && !school.locked) search()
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

    /** Schools where this one is, by the name typed, or every one there with none. */
    fun search() {
        val school = _state.value.school ?: return
        if (_state.value.searching) return
        val place = school.place
        val country = place?.country ?: "NG"
        val search = SchoolSearch(
            country = country,
            state = place?.state?.takeIf { country == "NG" && it.isNotEmpty() },
            q = name.trim().take(SCHOOL_NAME_MAX).ifEmpty { null },
        )
        _state.update { it.copy(searching = true, refusal = null) }
        viewModelScope.launch {
            try {
                val found = app.api.searchSchools(search).filter { it.slug != school.slug }
                _state.update { it.copy(found = found, refused = null, searching = false, answers = it.answers + 1) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val words = when {
                    schoolsClosed(e) -> closedWords(e)
                    e is ApiException && e.status == 429 -> "You have searched a lot in a short time. Wait a minute and try again."
                    e is ApiException && e.status == 400 -> reasonOf(e) ?: "Check the search and try again."
                    else -> "The search did not go through. Check your connection and try again."
                }
                _state.update { it.copy(found = null, refused = words, searching = false, answers = it.answers + 1) }
            }
        }
    }

    /** "Same school": suggests that this school and [other] are one, then opens History with the note. */
    fun merge(other: SchoolResult) {
        val school = _state.value.school ?: return
        if (_state.value.merging != null) return
        _state.update { it.copy(merging = other.slug, refusal = null) }
        viewModelScope.launch {
            try {
                val change = app.api.suggestSchoolMerge(school.slug, other.slug)
                app.schoolChanges.changed(doneText(ChangeDone.Merge, change.status), NoteAt.history(school.slug), change.id, from = this@SameSchoolViewModel)
                openHistory(app, school.slug)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(refusal = other.slug to changeRefusal(e, "Could not suggest it. Try again.", SUGGESTED_TOO_MANY)) }
            } finally {
                _state.update { it.copy(merging = null) }
            }
        }
    }
}

@Composable
fun SameSchoolScreen(route: Route.SameSchool) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "same-school-${route.slug}") { SameSchoolViewModel(app, route.slug, route.q) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val school = state.school
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Same school as another?", onBack = { app.navigator.pop() })
        when {
            state.missing -> Problem("This school does not exist.", onRetry = null)
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            school == null && state.failed -> Problem("This page could not be loaded. Check your connection and try again.", { viewModel.load() })
            school == null -> Loading()
            else -> SameSchool(school, state, viewModel)
        }
    }
}

@Composable
private fun SameSchool(school: SchoolPage, state: SameSchoolState, viewModel: SameSchoolViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val focus = LocalFocusManager.current
    val countries = app.platform.countryNames
    val results = remember { BringIntoViewRequester() }
    LaunchedEffect(state.answers) { if (state.answers > 0) results.bringIntoView() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(ListGutter),
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextAction(school.name, { openSchool(app, school.slug) }, description = "Back to ${school.name}")
            Text(
                "If this school is on the list twice, find the other one and say they are the same school.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
        }
        when {
            school.mine == null -> Panel {
                Text("Add this school to your schools to say it is the same as another.", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                TextAction("Back to the school", { openSchool(app, school.slug) })
            }
            school.locked -> Panel {
                LockedLine("Site moderators locked this school’s details, so it cannot be merged for now. Members can still add it to their schools.")
            }
            else -> {
                Panel {
                    PanelTitle("Find the other school")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Bullet("Members of both schools answer first.")
                        Bullet("The school with more members stays. The other’s names, places and members come together with it.")
                        Bullet("Anyone who is moved can go back with This isn’t my school.")
                    }
                    Field(
                        viewModel.name,
                        { if (it.length <= SCHOOL_NAME_MAX) viewModel.name = it },
                        "Name of the other school",
                        placeholder = "Adventist",
                        onDone = { focus.clearFocus(); viewModel.search() },
                        hint = "Searches ${searchArea(school.place, countries)}. Leave it empty to see every school there.",
                    )
                    PrimaryButton("Search", { focus.clearFocus(); viewModel.search() }, busy = state.searching)
                }
                state.refused?.let { words ->
                    Panel(Modifier.bringIntoViewRequester(results)) { FormError(words) }
                }
                state.found?.let { found ->
                    Panel(Modifier.bringIntoViewRequester(results)) {
                        PanelTitle(
                            when (found.size) {
                                0 -> "No other school found"
                                1 -> "1 school found"
                                else -> "${grouped(found.size)} schools found"
                            },
                        )
                        if (found.isEmpty()) {
                            Text("Try fewer words or another spelling.", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                        } else {
                            Rows(found) { other -> OtherSchool(other, state, viewModel) }
                        }
                    }
                }
            }
        }
        HistoryLine("Merges and every other change are on the school’s", "page.", school.slug, Modifier.padding(horizontal = 6.dp))
    }
}

/** A school found: its name (which opens it), kind, place and members, and Same school with a question first. */
@Composable
private fun OtherSchool(other: SchoolResult, state: SameSchoolState, viewModel: SameSchoolViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    var confirming by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open the school") { app.navigator.push(Route.School(other.slug)) },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(other.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.ink)
            val where = listOfNotNull(
                kindLabel(other.kind),
                other.place?.let { placeText(it, app.platform.countryNames) },
                if (other.operating == "closed") closedText(other.closedYear) else null,
            ).filter { it.isNotBlank() }
            Text(where.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            Text(resultPeople(other, null), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
        }
        SecondaryButton(
            "Same school",
            { confirming = true },
            Modifier.semantics { contentDescription = "Same school: ${other.name}" },
            enabled = state.merging == null,
        )
        FormError(state.refusal?.takeIf { it.first == other.slug }?.second)
    }
    if (confirming) {
        Confirm(
            title = "Is “${other.name}” the same school?",
            text = "Members of both schools answer first. If it goes live, the two become one school, and anyone moved can go back.",
            action = "Same school",
            onConfirm = { confirming = false; viewModel.merge(other) },
            onDismiss = { confirming = false },
            danger = false,
        )
    }
}

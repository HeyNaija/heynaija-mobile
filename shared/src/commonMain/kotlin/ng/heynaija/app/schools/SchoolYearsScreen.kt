package ng.heynaija.app.schools

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.nav.Navigator
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Confirm
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.TopBar

// The member's years at one of their schools, who can find them there and how people
// there knew them, and Remove (the web's /schools/<slug>/years, ADR 0055). The school's
// page shows them in a line that opens this, and saving goes back to that page.

data class SchoolYearsState(
    val school: SchoolPage? = null,
    val failed: Boolean = false,
    val closed: String? = null,
    val missing: Boolean = false,
    val saving: Boolean = false,
    val removing: Boolean = false,
    val error: String? = null,
    /** Where the screen goes now that its work is done; null while it is not. */
    val leave: YearsLeave? = null,
)

/** Why the years screen closes: saved, removed, or a school that is not the member's or joined another. */
sealed interface YearsLeave {
    data object Saved : YearsLeave
    data object Removed : YearsLeave
    data object NotMine : YearsLeave
    data class Merged(val slug: String) : YearsLeave
}

class SchoolYearsViewModel(private val app: AppState, private val slug: String, private val known: Boolean) : ViewModel() {
    private val _state = MutableStateFlow(SchoolYearsState())
    val state: StateFlow<SchoolYearsState> = _state.asStateFlow()

    /** The form, kept here so it stays as typed. */
    val years = YearsForm()

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                val school = app.api.school(slug)
                val merged = school.mergedInto
                val mine = school.mine
                when {
                    merged != null && merged != slug -> _state.update { it.copy(leave = YearsLeave.Merged(merged)) }
                    mine == null -> _state.update { it.copy(leave = YearsLeave.NotMine) }
                    else -> {
                        years.fill(mine)
                        if (known) years.knownOpen = true
                        _state.update { it.copy(school = school) }
                    }
                }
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

    fun save() {
        val school = _state.value.school ?: return
        if (_state.value.saving || _state.value.removing) return
        val entry = years.entryFor(school)
        if (entry == null) {
            _state.update { it.copy(error = years.problem()) }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                app.api.setSchoolEntry(slug, entry)
                app.schoolChanges.changed(note = "Saved.", at = NoteAt.school(slug), from = this@SchoolYearsViewModel)
                _state.update { it.copy(leave = YearsLeave.Saved) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = entrySaveWords(e)) }
            }
        }
    }

    /** Takes it off the member's list; the school stays for everyone else. Find your set says so. */
    fun remove() {
        if (_state.value.saving || _state.value.removing) return
        _state.update { it.copy(removing = true) }
        viewModelScope.launch {
            try {
                app.api.removeSchool(slug)
                app.schoolChanges.changed(note = "Removed from your schools.", from = this@SchoolYearsViewModel)
                _state.update { it.copy(leave = YearsLeave.Removed) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(removing = false) }
                app.say(reasonOf(e) ?: "Could not remove it. Check your connection and try again.")
            }
        }
    }
}

/** From the years screen of [slug] to where [leave] says, so that Back never leads to the form again. */
fun leaveYears(navigator: Navigator, slug: String, leave: YearsLeave) {
    fun toSchool(slug: String) {
        val open = navigator.stack.lastOrNull { (it.route as? Route.School)?.slug == slug }?.route
        if (open != null) navigator.returnTo(open) else navigator.replace(Route.School(slug))
    }
    when (leave) {
        YearsLeave.Saved, YearsLeave.NotMine -> toSchool(slug)
        is YearsLeave.Merged -> navigator.replace(Route.SchoolYears(leave.slug))
        YearsLeave.Removed ->
            if (navigator.stack.any { it.route == Route.Schools }) {
                navigator.returnTo(Route.Schools)
            } else {
                navigator.closeUnder { (it as? Route.School)?.slug == slug }
                navigator.replace(Route.Schools)
            }
    }
}

@Composable
fun SchoolYearsScreen(route: Route.SchoolYears) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "school-years-${route.slug}") { SchoolYearsViewModel(app, route.slug, route.known) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    // From here, not the view model: only while this screen is the one shown, so it never moves another tab.
    LaunchedEffect(state.leave) { state.leave?.let { leaveYears(app.navigator, route.slug, it) } }
    val school = state.school
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Your years here", onBack = { app.navigator.pop() })
        when {
            state.missing -> Problem("This school does not exist.", onRetry = null)
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            school == null && state.failed -> Problem("Your years could not be loaded. Check your connection and try again.", viewModel::load)
            school == null -> Loading()
            else -> YearsPage(school, state, viewModel, toKnown = route.known)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YearsPage(school: SchoolPage, state: SchoolYearsState, viewModel: SchoolYearsViewModel, toKnown: Boolean) {
    val colors = HeyNaija.colors
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    var confirming by remember { mutableStateOf(false) }
    // Opened to add the name they went by: that part is last in the form, so start there.
    LaunchedEffect(Unit) {
        if (toKnown) {
            delay(350) // the screen has slid in and the part has opened
            scroll.animateScrollTo(scroll.maxValue)
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(ListGutter),
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(school.name, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text("You can change your years 3 times a month at each school.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                EntryFields(school, viewModel.years)
                PrimaryButton(if (state.saving) "Saving…" else "Save", { focus.clearFocus(); viewModel.save() }, busy = state.saving)
                FormError(state.error)
                HorizontalDivider(color = colors.line)
                TextAction(if (state.removing) "Removing…" else "Remove from my schools", { if (!state.removing) confirming = true }, danger = true)
            }
        }
    }
    if (confirming) {
        Confirm(
            title = "Remove this school?",
            text = "Your years and what people there knew you by are deleted, and you leave its circles. The school stays for everyone else.",
            action = "Remove",
            onConfirm = { confirming = false; viewModel.remove() },
            onDismiss = { confirming = false },
        )
    }
}

package ng.heynaija.app.schools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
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
import ng.heynaija.app.api.AddSchoolAnswer
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.NewSchool
import ng.heynaija.app.api.SchoolPlaces
import ng.heynaija.app.api.SchoolResult
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.SchoolPrefill
import ng.heynaija.app.nav.WholeTabBarAtTop
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.FieldLabel
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar

// Add a school (the web's /schools/new, ADR 0050): any school a member went to,
// even one that has closed or was never online, with their years there.

data class AddSchoolState(
    val places: SchoolPlaces? = null,
    val countries: List<Pair<String, String>> = emptyList(),
    val loaded: Boolean = false,
    val failed: Boolean = false,
    val closed: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** "Is it one of these?": schools already here with a name and place like the one being added. */
    val matches: List<SchoolResult>? = null,
)

class AddSchoolViewModel(private val app: AppState, prefill: SchoolPrefill) : ViewModel() {
    private val _state = MutableStateFlow(AddSchoolState())
    val state: StateFlow<AddSchoolState> = _state.asStateFlow()

    var kind by mutableStateOf("secondary_school")
    var name by mutableStateOf(prefill.name.orEmpty())
    var otherNames by mutableStateOf("")
    val place = PlaceForm(prefill.country, prefill.state, prefill.lga, prefill.town)
    var operating by mutableStateOf("unknown")
    var closedYear by mutableStateOf("")
    /** "More about the school" is open. */
    var moreOpen by mutableStateOf(false)
    val years = YearsForm()

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                val places = app.api.schoolPlaces()
                place.keepKnown(places)
                _state.update { it.copy(places = places, countries = countryChoices(places.countries, app.platform.countryNames), loaded = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (schoolsClosed(e)) _state.update { it.copy(closed = closedWords(e)) }
                else _state.update { it.copy(failed = true) }
            }
        }
    }

    /** What is missing before the form can go, in the web's words where it has them; null when nothing is. */
    private fun missing(): String? = when {
        name.isBlank() -> "Give the school’s name."
        place.inNigeria && place.state.isEmpty() -> "Choose the state it is in."
        place.town.isBlank() -> if (place.inNigeria) "Give the town or area it is in." else "Give the city or town it is in."
        years.setProblem() != null -> years.setProblem()
        years.otherSetProblem() != null -> years.otherSetProblem()
        years.entry() == null -> YEARS_NEEDED
        operating == "closed" && closedYear.isNotBlank() && yearOf(closedYear) == null -> "Give the year it closed, like 2011, or leave it empty."
        else -> null
    }

    /** Sends the form; [confirmNew] after the member said theirs is not one of the matches. */
    fun add(confirmNew: Boolean = false) {
        if (_state.value.busy) return
        missing()?.let { words -> _state.update { it.copy(error = words) }; return }
        val entry = years.entry() ?: return
        val inNigeria = place.inNigeria
        val school = NewSchool(
            kind = kind,
            name = name.trim(),
            otherNames = otherNames.split(',').map { it.trim() }.filter { it.isNotEmpty() },
            country = place.country,
            state = place.state.takeIf { inNigeria && it.isNotEmpty() },
            lga = place.lga.takeIf { inNigeria && it.isNotEmpty() },
            town = place.town.trim(),
            landmark = place.landmark.trim().ifEmpty { null },
            operating = operating,
            closedYear = if (operating == "closed") yearOf(closedYear) else null,
            entry = entry.copy(siteId = null),
            confirmNew = confirmNew,
        )
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                when (val answer = app.api.addSchool(school)) {
                    is AddSchoolAnswer.Added -> {
                        app.schoolChanges.changed()
                        _state.update { it.copy(busy = false, matches = null) }
                        app.navigator.replace(Route.School(answer.slug, added = true))
                    }
                    is AddSchoolAnswer.Matches -> _state.update { it.copy(busy = false, matches = answer.matches) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val words = when {
                    schoolsClosed(e) -> closedWords(e)
                    e is ApiException && e.status >= 500 -> "Could not add it. Try again in a moment."
                    e is ApiException -> refusalWords(e, "Could not add it. Check each field.")
                    else -> "Could not add it. Check your connection and try again."
                }
                // A refusal after "No, mine is a different school" shows on the form, where it can be put right.
                _state.update { it.copy(busy = false, error = words, matches = null) }
            }
        }
    }

    /** "Change what I wrote": back to the form, as it was. */
    fun change() = _state.update { it.copy(matches = null) }
}

@Composable
fun AddSchoolScreen(route: Route.AddSchool) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "add-school") { AddSchoolViewModel(app, route.prefill) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Add a school", onBack = { app.navigator.pop() })
        when {
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            !state.loaded && state.failed -> Problem("This page could not be loaded. Check your connection and try again.", viewModel::load)
            !state.loaded -> Loading()
            else -> {
                val scroll = rememberScrollState()
                WholeTabBarAtTop(scroll)
                // The matches, or an error, replace what was in view: start from the top of them.
                LaunchedEffect(state.matches) { if (state.matches != null) scroll.scrollTo(0) }
                Column(
                    Modifier.fillMaxSize().verticalScroll(scroll).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
                    verticalArrangement = Arrangement.spacedBy(ListGutter),
                ) {
                    Text(
                        "Any school you went to can be added, even one that has closed or was never online. Give its name and place as they were in your years, so people from your set find it.",
                        Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = HeyNaija.colors.muted,
                    )
                    val matches = state.matches
                    if (matches != null) PossibleMatches(matches, state.busy, viewModel)
                    else AddSchoolForm(state, viewModel)
                }
            }
        }
    }
}

@Composable
private fun AddSchoolForm(state: AddSchoolState, viewModel: AddSchoolViewModel) {
    val app = LocalApp.current
    val focus = LocalFocusManager.current
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            PickerField("Kind of school", viewModel.kind, SCHOOL_KINDS, { viewModel.kind = it }, placeholder = "Secondary school")
            Field(
                viewModel.name,
                { if (it.length <= SCHOOL_NAME_MAX) viewModel.name = it },
                "Name",
                placeholder = nameExample(viewModel.kind),
                hint = "Its full name, as it was when you were there. Short forms like SDA, GSS or FGC are fine.",
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FieldLabel("Where it is", modifier = Modifier.semantics { heading() })
                Hint("Where it was in your years. If it moved, give the place you went to.")
                PlaceFields(viewModel.place, state.places, state.countries)
            }
            YearsFields(viewModel.years, viewModel.kind)
            // Helpful to others, needed by nobody: folded, so the form is only what adding takes (ADR 0055).
            Fold("More about the school (optional)", viewModel.moreOpen, { viewModel.moreOpen = !viewModel.moreOpen }) {
                Field(
                    viewModel.otherNames,
                    { if (it.length <= OTHER_NAMES_MAX) viewModel.otherNames = it },
                    "Other names",
                    placeholder = "SDA Eleyi, Adventist High School",
                    hint = "What people also call it, or its old names, separated by commas. Up to 3.",
                )
                LandmarkField(viewModel.place)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceGroup("Is it still open?") {
                        for ((value, label) in OPERATING_CHOICES) {
                            RadioChoice(label, viewModel.operating == value, { viewModel.operating = value })
                        }
                    }
                    if (viewModel.operating == "closed") {
                        YearField(viewModel.closedYear, { viewModel.closedYear = it }, "Year it closed", Modifier.widthIn(max = 200.dp), optional = true)
                    }
                }
            }
            FormError(state.error)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(if (state.busy) "Adding…" else "Add this school", { focus.clearFocus(); viewModel.add() }, busy = state.busy)
                SecondaryButton("Cancel", { app.navigator.pop() })
            }
        }
    }
}

/** "Is it one of these?": the schools the one being added may be, before it is added. Counts only, never names of people. */
@Composable
private fun PossibleMatches(matches: List<SchoolResult>, busy: Boolean, viewModel: AddSchoolViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val typed = viewModel.years.entry()?.copy(siteId = null)
    Panel {
        PanelTitle(
            "Is it one of these?",
            "${if (matches.size == 1) "This school is already here" else "These schools are already here"}, with a name and place like yours. If one of them is yours, open it and add it there, so your set finds you in one place. Your years are filled in for you.",
        )
        Rows(matches) { school ->
            SchoolResultRow(school, null, app.platform.countryNames) { app.navigator.push(Route.School(school.slug, typed = typed)) }
        }
        HorizontalDivider(color = colors.line)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(if (busy) "Adding…" else "No, mine is a different school", { viewModel.add(confirmNew = true) }, enabled = !busy)
            TextAction("Change what I wrote", viewModel::change)
        }
    }
}

package ng.heynaija.app.schools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ChangeInput
import ng.heynaija.app.api.NameInput
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.api.SchoolPlace
import ng.heynaija.app.api.SchoolPlaces
import ng.heynaija.app.api.SiteInput
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.CountryNames
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.FieldLabel
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.TopBar

// Suggest a change (the web's /schools/<slug>/change, ADR 0052): one form for each
// kind of change to a school's names, places and details. Each sends one change and
// opens the school's History, with a note in the change's card. For members who
// have the school on their list, while it is not locked.

/** A name or a short form, as the forms list them. */
data class NameChoice(val id: String, val name: String, val shortForm: Boolean, val fromYear: Int? = null, val toYear: Int? = null)

/** A school's full names, then its short forms. A name the API sent without an id cannot be chosen. */
fun nameChoices(school: SchoolPage): List<NameChoice> =
    school.names.filter { it.id.isNotBlank() }.map { NameChoice(it.id, it.name, false, it.fromYear, it.toYear) } +
        school.shortForms.filter { it.id.isNotBlank() }.map { NameChoice(it.id, it.name, true) }

/** "SDA Eleyi · 1976–2003", or "SDA (short form)". */
fun nameLabel(choice: NameChoice): String =
    if (choice.shortForm) "${choice.name} (short form)" else listOfNotNull(choice.name, spanText(choice.fromYear, choice.toYear)).joinToString(" · ")

/** A place with its years. */
fun placeLabel(place: SchoolPlace, countries: CountryNames): String =
    listOfNotNull(placeText(place, countries), spanText(place.fromYear, place.toYear)).joinToString(" · ")

private fun yearText(year: Int?): String = year?.toString().orEmpty()

/** The words a form's years are checked against: empty, or a year. */
private fun optionalYear(text: String): Result<Int?> =
    if (text.isBlank()) Result.success(null) else yearOf(text)?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())

const val YEARS_WORDS = "Give years like 1976, or leave them empty."

/** A name, whether it is a short form, and its years, as a form keeps them. */
class NameForm {
    var name by mutableStateOf("")
    var shortForm by mutableStateOf(false)
    var fromYear by mutableStateOf("")
    var toYear by mutableStateOf("")

    fun fill(choice: NameChoice?) {
        name = choice?.name.orEmpty()
        shortForm = choice?.shortForm == true
        fromYear = yearText(choice?.fromYear)
        toYear = yearText(choice?.toYear)
    }

    /** What to send, or what to fix first. A short form has no years. */
    fun input(): Result<NameInput> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("Give the name."))
        val from = if (shortForm) Result.success(null) else optionalYear(fromYear)
        val to = if (shortForm) Result.success(null) else optionalYear(toYear)
        if (from.isFailure || to.isFailure) return Result.failure(IllegalArgumentException(YEARS_WORDS))
        return Result.success(NameInput(name.trim(), shortForm, from.getOrNull(), to.getOrNull()))
    }
}

/** A place, a landmark, and its years, as a form keeps them. */
class SiteForm {
    var place by mutableStateOf(PlaceForm())
    var fromYear by mutableStateOf("")
    var toYear by mutableStateOf("")

    fun fill(site: SchoolPlace?) {
        place = PlaceForm(site?.country, site?.state, site?.lga, site?.town, site?.landmark)
        fromYear = yearText(site?.fromYear)
        toYear = yearText(site?.toYear)
    }

    fun input(): Result<SiteInput> {
        val form = place
        val inNigeria = form.inNigeria
        val missing = when {
            inNigeria && form.state.isEmpty() -> "Choose the state it is in."
            form.town.isBlank() -> if (inNigeria) "Give the town or area it is in." else "Give the city or town it is in."
            else -> null
        }
        if (missing != null) return Result.failure(IllegalArgumentException(missing))
        val from = optionalYear(fromYear)
        val to = optionalYear(toYear)
        if (from.isFailure || to.isFailure) return Result.failure(IllegalArgumentException(YEARS_WORDS))
        return Result.success(
            SiteInput(
                country = form.country,
                state = form.state.takeIf { inNigeria && it.isNotEmpty() },
                lga = form.lga.takeIf { inNigeria && form.state.isNotEmpty() && it.isNotEmpty() },
                town = form.town.trim(),
                landmark = form.landmark.trim().ifEmpty { null },
                fromYear = from.getOrNull(),
                toYear = to.getOrNull(),
            ),
        )
    }
}

/** The details: its kind, the year it opened, and whether it is open, closed (and when) or not known. */
class DetailsForm {
    var kind by mutableStateOf("secondary_school")
    var openedYear by mutableStateOf("")
    var operating by mutableStateOf("unknown")
    var closedYear by mutableStateOf("")

    fun fill(school: SchoolPage) {
        kind = school.kind
        openedYear = yearText(school.openedYear)
        operating = school.operating.takeIf { it == "open" || it == "closed" } ?: "unknown"
        closedYear = yearText(school.closedYear)
    }

    fun input(): Result<ChangeInput.Details> {
        if (SCHOOL_KINDS.none { it.first == kind }) return Result.failure(IllegalArgumentException("Choose the kind of school."))
        val opened = optionalYear(openedYear).getOrElse {
            return Result.failure(IllegalArgumentException("Give the year it opened, like 1976, or leave it empty."))
        }
        val closed = if (operating == "closed") {
            optionalYear(closedYear).getOrElse { return Result.failure(IllegalArgumentException("Give the year it closed, like 2011, or leave it empty.")) }
        } else {
            null
        }
        return Result.success(ChangeInput.Details(kind, opened, operating, closed))
    }
}

/** The forms on Suggest a change, one change each. */
enum class SuggestForm { NameChange, NameAdd, NameRemove, SiteChange, SiteAdd, SiteRemove, Details }

data class SuggestChangeState(
    val school: SchoolPage? = null,
    val places: SchoolPlaces? = null,
    /** Every country but Nigeria, by name. */
    val countries: List<Pair<String, String>> = emptyList(),
    val failed: Boolean = false,
    val closed: String? = null,
    val missing: Boolean = false,
    /** The form whose change is on its way. */
    val sending: SuggestForm? = null,
    /** What to fix, or the API's words, under the form that was sent. */
    val error: Pair<SuggestForm, String>? = null,
)

class SuggestChangeViewModel(private val app: AppState, private val slug: String) : ViewModel() {
    private val _state = MutableStateFlow(SuggestChangeState())
    val state: StateFlow<SuggestChangeState> = _state.asStateFlow()

    // The forms, kept here so that they stay as typed on the back stack.
    var nameTarget by mutableStateOf("")
        private set
    val nameChange = NameForm()
    val nameAdd = NameForm()
    var nameRemoveTarget by mutableStateOf("")
    var siteTarget by mutableStateOf("")
        private set
    val siteChange = SiteForm()
    val siteAdd = SiteForm()
    var siteRemoveTarget by mutableStateOf("")
    val details = DetailsForm()

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                val (school, places) = coroutineScope {
                    val school = async { app.api.school(slug) }
                    val places = async { app.api.schoolPlaces() }
                    school.await() to places.await()
                }
                // Changes to a merged school are made at the school it joined.
                val merged = school.mergedInto
                if (merged != null && merged != slug) {
                    if ((app.navigator.page.route as? Route.SuggestSchoolChange)?.slug == slug) app.navigator.replace(Route.SuggestSchoolChange(merged))
                    return@launch
                }
                fill(school)
                _state.update {
                    it.copy(school = school, places = places, countries = countryChoices(places.countries, app.platform.countryNames))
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

    /** Each form starts from what the school says now: its first name and place, and its details. */
    private fun fill(school: SchoolPage) {
        val names = nameChoices(school)
        chooseName(names.firstOrNull()?.id.orEmpty(), names)
        nameRemoveTarget = names.firstOrNull()?.id.orEmpty()
        chooseSite(school.places.firstOrNull()?.id.orEmpty(), school.places)
        siteRemoveTarget = school.places.firstOrNull()?.id.orEmpty()
        details.fill(school)
    }

    /** Which name to change: its fields fill with what it says now. */
    fun chooseName(id: String, names: List<NameChoice> = _state.value.school?.let(::nameChoices).orEmpty()) {
        nameTarget = id
        nameChange.fill(names.firstOrNull { it.id == id })
    }

    /** Which place to change: its fields fill with what it says now. */
    fun chooseSite(id: String, sites: List<SchoolPlace> = _state.value.school?.places.orEmpty()) {
        siteTarget = id
        siteChange.fill(sites.firstOrNull { it.id == id })
    }

    /** Sends the change [form] holds, then opens History with its note. */
    fun send(form: SuggestForm) {
        if (_state.value.sending != null) return
        val school = _state.value.school ?: return
        val change: Result<ChangeInput> = when (form) {
            SuggestForm.NameChange -> target(nameTarget, "Choose the name.").mapCatching { id -> ChangeInput.Name(id, nameChange.input().getOrThrow()) }
            SuggestForm.NameAdd -> nameAdd.input().map { ChangeInput.Name(null, it) }
            SuggestForm.NameRemove -> target(nameRemoveTarget, "Choose the name.").map { ChangeInput.Name(it, null) }
            SuggestForm.SiteChange -> target(siteTarget, "Choose the place.").mapCatching { id -> ChangeInput.Site(id, siteChange.input().getOrThrow()) }
            SuggestForm.SiteAdd -> siteAdd.input().map { ChangeInput.Site(null, it) }
            SuggestForm.SiteRemove -> target(siteRemoveTarget, "Choose the place.").map { ChangeInput.Site(it, null) }
            SuggestForm.Details -> details.input()
        }
        val input = change.getOrElse {
            _state.update { s -> s.copy(error = form to (it.message ?: "Could not send it. Check each field.")) }
            return
        }
        _state.update { it.copy(sending = form, error = null) }
        viewModelScope.launch {
            try {
                val sent = app.api.suggestSchoolChange(school.slug, input)
                app.schoolChanges.changed(doneText(ChangeDone.Suggest, sent.status), NoteAt.history(school.slug), sent.id, from = this@SuggestChangeViewModel)
                openHistory(app, school.slug)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = form to changeRefusal(e, "Could not send it. Check each field.", SUGGESTED_TOO_MANY)) }
            } finally {
                _state.update { it.copy(sending = null) }
            }
        }
    }

    private fun target(id: String, missing: String): Result<String> =
        if (id.isBlank()) Result.failure(IllegalArgumentException(missing)) else Result.success(id)
}

/** The school's History in place of this screen, or back to it where it is open under it. */
fun openHistory(app: AppState, slug: String) {
    val navigator = app.navigator
    val history = Route.SchoolHistory(slug)
    if (navigator.stack.any { it.route == history }) navigator.returnTo(history) else navigator.replace(history)
}

@Composable
fun SuggestChangeScreen(route: Route.SuggestSchoolChange) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "suggest-change-${route.slug}") { SuggestChangeViewModel(app, route.slug) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val school = state.school
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Suggest a change", onBack = { app.navigator.pop() })
        when {
            state.missing -> Problem("This school does not exist.", onRetry = null)
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            school == null && state.failed -> Problem("This page could not be loaded. Check your connection and try again.", viewModel::load)
            school == null -> Loading()
            else -> SuggestChange(school, state, viewModel)
        }
    }
}

@Composable
private fun SuggestChange(school: SchoolPage, state: SuggestChangeState, viewModel: SuggestChangeViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(ListGutter),
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextAction(school.name, { openSchool(app, school.slug) }, description = "Back to ${school.name}")
            Text(
                "Members correct the list of schools themselves. Each form sends one change. Everything is kept on the school’s History page, where any change can be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
        }
        when {
            school.mine == null -> Panel {
                Text("Add this school to your schools to suggest changes to it.", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                TextAction("Back to the school", { openSchool(app, school.slug) })
            }
            school.locked -> Panel {
                LockedLine("Site moderators locked this school’s details, so nobody can suggest changes for now. Members can still add it to their schools.")
                HistoryLine("See what changed on its", "page.", school.slug)
            }
            else -> {
                Panel {
                    PanelTitle("How your change goes live")
                    Text(
                        if (school.people.none) "You are the only member who has this school on their list, so your change goes live at once. Members who add it later can undo it."
                        else "Other members who have this school answer first. It goes live when one of them says Yes, or after 3 days if nobody says No.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.ink,
                    )
                    HistoryLine(
                        "Only one change at a time can wait for each name, each place and the details. Answer a waiting change on the",
                        "page first.",
                        school.slug,
                    )
                }
                NameForms(school, state, viewModel)
                PlaceForms(school, state, viewModel)
                Panel {
                    PanelTitle("Details")
                    SuggestFormBody(SuggestForm.Details, "Change the details", state, viewModel) { DetailsFields(viewModel.details) }
                }
            }
        }
    }
}

@Composable
private fun NameForms(school: SchoolPage, state: SuggestChangeState, viewModel: SuggestChangeViewModel) {
    val names = nameChoices(school)
    val options = names.map { it.id to nameLabel(it) }
    Panel {
        PanelTitle("Names")
        if (names.isNotEmpty()) {
            SuggestFormBody(SuggestForm.NameChange, "Change the name", state, viewModel, "Change a name", "Fix its words or its years.") {
                PickerField("Which name", viewModel.nameTarget, options, { viewModel.chooseName(it) }, placeholder = "Choose")
                NameFields(viewModel.nameChange)
            }
            HorizontalDivider(color = HeyNaija.colors.line)
        }
        SuggestFormBody(SuggestForm.NameAdd, "Add the name", state, viewModel, "Add a name or short form", "An old name with its years, or what people also call it.") {
            NameFields(viewModel.nameAdd)
        }
        if (names.isNotEmpty()) {
            HorizontalDivider(color = HeyNaija.colors.line)
            SuggestFormBody(SuggestForm.NameRemove, "Remove the name", state, viewModel, "Remove a name", "A school keeps at least one name that is not a short form.") {
                PickerField("Which name", viewModel.nameRemoveTarget, options, { viewModel.nameRemoveTarget = it }, placeholder = "Choose")
            }
        }
    }
}

@Composable
private fun PlaceForms(school: SchoolPage, state: SuggestChangeState, viewModel: SuggestChangeViewModel) {
    val countries = LocalApp.current.platform.countryNames
    val sites = school.places.filter { it.id.isNotBlank() }
    val options = sites.map { it.id to placeLabel(it, countries) }
    Panel {
        PanelTitle("Places")
        if (sites.isNotEmpty()) {
            SuggestFormBody(SuggestForm.SiteChange, "Change the place", state, viewModel, "Change a place", "Fix where it is, a landmark, or the years it was there.") {
                PickerField("Which place", viewModel.siteTarget, options, { viewModel.chooseSite(it) }, placeholder = "Choose")
                SiteFields(viewModel.siteChange, state)
            }
            HorizontalDivider(color = HeyNaija.colors.line)
        }
        SuggestFormBody(SuggestForm.SiteAdd, "Add the place", state, viewModel, "Add a place", "Another place it was, if it moved.") {
            SiteFields(viewModel.siteAdd, state)
        }
        if (sites.isNotEmpty()) {
            HorizontalDivider(color = HeyNaija.colors.line)
            SuggestFormBody(
                SuggestForm.SiteRemove,
                "Remove the place",
                state,
                viewModel,
                "Remove a place",
                "A school keeps at least one place. A place members chose as theirs can be changed, but not removed.",
            ) {
                PickerField("Which place", viewModel.siteRemoveTarget, options, { viewModel.siteRemoveTarget = it }, placeholder = "Choose")
            }
        }
    }
}

/** One form: its heading, its fields, the button that sends it, and what to fix or the API's words under it. */
@Composable
private fun SuggestFormBody(
    form: SuggestForm,
    button: String,
    state: SuggestChangeState,
    viewModel: SuggestChangeViewModel,
    title: String? = null,
    hint: String? = null,
    fields: @Composable () -> Unit,
) {
    val focus = LocalFocusManager.current
    val colors = HeyNaija.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (title != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                if (hint != null) Hint(hint)
            }
        }
        fields()
        val sending = state.sending == form
        PrimaryButton(if (sending) "Sending…" else button, { focus.clearFocus(); viewModel.send(form) }, enabled = state.sending == null, busy = sending)
        FormError(state.error?.takeIf { it.first == form }?.second)
    }
}

/** A name, whether it is a short form, and its years (a short form has none). */
@Composable
private fun NameFields(form: NameForm) {
    Field(
        form.name,
        { if (it.length <= SCHOOL_NAME_MAX) form.name = it },
        "Name",
        placeholder = "Seventh-day Adventist Secondary School",
    )
    CheckChoice("It is a short form, like SDA or FGC", form.shortForm) { form.shortForm = it }
    if (form.shortForm) Hint("A short form has no years. It shows under “Also called”.")
    else SpanFields(form.fromYear, { form.fromYear = it }, form.toYear, { form.toYear = it }, "The years the school had this name. Leave them empty if you are not sure.")
}

/** A place: where it is, a landmark, and its years. */
@Composable
private fun SiteFields(form: SiteForm, state: SuggestChangeState) {
    PlaceFields(form.place, state.places, state.countries)
    LandmarkField(form.place)
    SpanFields(form.fromYear, { form.fromYear = it }, form.toYear, { form.toYear = it }, "The years the school was here. Leave them empty if you are not sure.")
}

/** The years something was so: From and Until, both optional. */
@Composable
private fun SpanFields(from: String, onFrom: (String) -> Unit, to: String, onTo: (String) -> Unit, hint: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel("Years", optional = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            YearField(from, onFrom, "From", Modifier.weight(1f), placeholder = "1976")
            YearField(to, onTo, "Until", Modifier.weight(1f), placeholder = "2003")
        }
        Hint(hint)
    }
}

/** The details: kind, the year it opened, and whether it is open, closed (and when) or not known. */
@Composable
private fun DetailsFields(form: DetailsForm) {
    PickerField("Kind of school", form.kind, SCHOOL_KINDS, { form.kind = it }, placeholder = "Choose")
    YearField(form.openedYear, { form.openedYear = it }, "Year it opened", placeholder = "1976", optional = true)
    ChoiceGroup("Is it still open?") {
        for ((value, label) in OPERATING_CHOICES) RadioChoice(label, form.operating == value, { form.operating = value })
    }
    if (form.operating == "closed") YearField(form.closedYear, { form.closedYear = it }, "Year it closed", optional = true)
}

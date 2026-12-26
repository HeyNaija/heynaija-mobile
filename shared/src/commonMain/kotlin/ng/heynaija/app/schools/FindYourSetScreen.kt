package ng.heynaija.app.schools

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.CIRCLE_SET
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.FINDABLE_ONLY_ME
import ng.heynaija.app.api.MySchool
import ng.heynaija.app.api.SchoolChange
import ng.heynaija.app.api.SchoolPlaces
import ng.heynaija.app.api.SchoolResult
import ng.heynaija.app.api.SchoolSearch
import ng.heynaija.app.circles.circlesAt
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.SchoolPrefill
import ng.heynaija.app.nav.WholeTabBarAtTop
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.ui.intoViewAboveTabBar
import ng.heynaija.app.ui.rememberNow

// Find your set (the web's /schools, ADR 0050 to 0052): changes at your schools
// waiting for your answer, your schools with how many from your set and your years
// have added each, and a search by place, year and name.

data class FindYourSetState(
    val places: SchoolPlaces? = null,
    /** Every country but Nigeria, by name. */
    val countries: List<Pair<String, String>> = emptyList(),
    val mine: List<MySchool> = emptyList(),
    /** The member's circles (ADR 0053 in the web repository); empty when they could not be read. */
    val circles: List<Circle> = emptyList(),
    val loaded: Boolean = false,
    val failed: Boolean = false,
    /** Find your set is not open to this member: what to tell them. */
    val closed: String? = null,
    /** The search last sent, and what it found; null before the first. */
    val searched: SchoolSearch? = null,
    val results: List<SchoolResult>? = null,
    /** The API's words when it refused the search. */
    val refused: String? = null,
    val searching: Boolean = false,
    /** Counts each answer to a search, so the screen can bring it into view. */
    val answers: Int = 0,
    /** "Removed from your schools.", after a school was removed, or after an answer. */
    val note: String? = null,
    /** Changes and merges at your schools waiting for your answer (ADR 0052), oldest first. */
    val questions: List<SchoolChange> = emptyList(),
    /** Opened to find another school (Add another school, on Your circles): the search comes into view, once. */
    val toSearch: Boolean = false,
    /** The change whose answer is on its way. */
    val answering: String? = null,
    /** The API's words when it refused an answer: the change, and the words. */
    val answerRefusal: Pair<String, String>? = null,
)

class FindYourSetViewModel(private val app: AppState) : ViewModel() {
    private val _state = MutableStateFlow(FindYourSetState(note = app.schoolChanges.takeNote()?.text, toSearch = app.schoolChanges.takeToSearch()))
    val state: StateFlow<FindYourSetState> = _state.asStateFlow()

    // The search form, kept here so that it stays as it was on the back stack.
    val place = PlaceForm()
    var year by mutableStateOf("")
    var name by mutableStateOf("")
    /** "Search by town, year or another country" is open. */
    var moreOpen by mutableStateOf(false)
    var formError by mutableStateOf<String?>(null)

    init {
        load()
        viewModelScope.launch {
            app.schoolChanges.changed.collect { from ->
                app.schoolChanges.takeNote()?.let { note -> _state.update { it.copy(note = note.text) } }
                if (from !== this@FindYourSetViewModel) runCatching { refresh() }
            }
        }
    }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                val (places, mine, questions) = coroutineScope {
                    val places = async { app.api.schoolPlaces() }
                    val mine = async { app.api.mySchools() }
                    val questions = async { questions() }
                    val circles = async { circles() }
                    Triple(places.await(), mine.await(), questions.await()).also { _state.update { it.copy(circles = circles.await()) } }
                }
                place.keepKnown(places)
                _state.update {
                    it.copy(
                        places = places,
                        countries = countryChoices(places.countries, app.platform.countryNames),
                        mine = mine,
                        questions = questions ?: it.questions,
                        loaded = true,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (schoolsClosed(e)) _state.update { it.copy(closed = closedWords(e)) }
                else _state.update { it.copy(failed = true) }
            }
        }
    }

    /** A pull, or a school changed elsewhere: your schools again, and the last search. It throws if that fails. */
    suspend fun refresh() {
        val (mine, questions) = coroutineScope {
            val questions = async { questions() }
            val circles = async { circles() }
            (app.api.mySchools() to questions.await()).also { _state.update { it.copy(circles = circles.await()) } }
        }
        val searched = _state.value.searched
        val results = if (searched != null && _state.value.results != null) app.api.searchSchools(searched) else _state.value.results
        _state.update { it.copy(mine = mine, results = results, questions = questions ?: it.questions) }
    }

    /** The member's circles; none when they could not be read, so the page goes on without their links. */
    private suspend fun circles(): List<Circle> = try {
        app.api.circles()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    /** The questions, or null when they could not be read: the rest of the page does not wait on them. */
    private suspend fun questions(): List<SchoolChange>? = try {
        app.api.schoolQuestions()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Yes or No to one of the questions: the note says what came of it, and the questions are read again. */
    fun answer(change: SchoolChange, act: ChangeAct) {
        if (_state.value.answering != null) return
        _state.update { it.copy(answering = change.id, answerRefusal = null) }
        viewModelScope.launch {
            try {
                val after = app.api.actOnSchoolChange(change.id, act)
                app.schoolChanges.changed(from = this@FindYourSetViewModel)
                _state.update { it.copy(note = doneText(act.done, after.status)) }
                runCatching { refresh() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(answerRefusal = change.id to actRefusal(e, act)) }
            } finally {
                _state.update { it.copy(answering = null) }
            }
        }
    }

    /** The search, from the form; the answer shows under it. */
    fun search() {
        val typedYear = year.trim()
        val max = lagosYear() + YEARS_AHEAD
        val asYear = yearOf(typedYear)
        if (typedYear.isNotEmpty() && (asYear == null || asYear < FIRST_SCHOOL_YEAR || asYear > max)) {
            formError = "Give a year from $FIRST_SCHOOL_YEAR to $max, or leave it empty."
            return
        }
        formError = null
        val inNigeria = place.inNigeria
        val search = SchoolSearch(
            country = place.country,
            state = place.state.takeIf { inNigeria && it.isNotEmpty() },
            lga = place.lga.takeIf { inNigeria && place.state.isNotEmpty() && it.isNotEmpty() },
            town = place.town.trim().takeIf { it.isNotEmpty() },
            year = asYear,
            q = name.trim().takeIf { it.isNotEmpty() },
        )
        if (_state.value.searching) return
        _state.update { it.copy(searching = true) }
        viewModelScope.launch {
            try {
                val found = app.api.searchSchools(search)
                _state.update { it.copy(searched = search, results = found, refused = null, searching = false, answers = it.answers + 1, note = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (schoolsClosed(e)) {
                    _state.update { it.copy(closed = closedWords(e), searching = false) }
                    return@launch
                }
                val words = when {
                    e is ApiException && e.status == 429 -> "You have searched a lot in a short time. Wait a minute and try again."
                    e is ApiException && e.status == 400 -> reasonOf(e) ?: "Check the search and try again."
                    else -> "The search did not go through. Check your connection and try again."
                }
                _state.update { it.copy(searched = search, results = null, refused = words, searching = false, answers = it.answers + 1) }
            }
        }
    }

    fun dismissNote() = _state.update { it.copy(note = null) }

    /** The search has been brought into view, so coming back to this screen leaves it where it was. */
    fun atSearch() = _state.update { it.copy(toSearch = false) }
}

/** The Add a school form, filled in with the place and name searched for. */
fun prefillOf(search: SchoolSearch) = SchoolPrefill(country = search.country, state = search.state, lga = search.lga, town = search.town, name = search.q)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FindYourSetScreen() {
    val app = LocalApp.current
    val viewModel = viewModel(key = "find-your-set") { FindYourSetViewModel(app) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Find your set", onBack = { app.navigator.pop() })
        when {
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            !state.loaded && state.failed -> Problem("Find your set could not be loaded. Check your connection and try again.", viewModel::load)
            !state.loaded -> Loading()
            else -> PullToRefresh(viewModel::refresh) { FindYourSet(state, viewModel) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FindYourSet(state: FindYourSetState, viewModel: FindYourSetViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val focus = LocalFocusManager.current
    val results = remember { BringIntoViewRequester() }
    // A new answer to a search comes into view under the form.
    LaunchedEffect(state.answers) { if (state.answers > 0) results.bringIntoView() }
    // A note (a school removed, an answer saved) sits at the top: bring it into view.
    val scroll = rememberScrollState()
    WholeTabBarAtTop(scroll)
    LaunchedEffect(state.note) { if (state.note != null) scroll.animateScrollTo(0) }
    // Opened to find another school: the search, which several schools of your own push off the screen.
    var searchTop by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.toSearch, searchTop != null) {
        val top = searchTop
        if (state.toSearch && top != null) {
            scroll.animateScrollTo(top)
            viewModel.atSearch()
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(ListGutter),
    ) {
        Text(
            "Add a school you went to and your years there, and see who from your set is here.",
            Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        state.note?.let { Note(it) }
        if (state.questions.isNotEmpty()) Questions(state, viewModel)
        if (state.mine.isNotEmpty()) YourSchools(state.mine, state.circles)

        Panel(Modifier.onGloballyPositioned { searchTop = it.positionInParent().y.roundToInt() }) {
            PanelTitle(if (state.mine.isNotEmpty()) "Find another school" else "Find your school")
            // Its name and state find most schools; the rest is folded (ADR 0055).
            Field(
                viewModel.name,
                { if (it.length <= SCHOOL_NAME_MAX) viewModel.name = it },
                "Name of the school",
                placeholder = "FGC Enugu",
                onDone = { focus.clearFocus(); viewModel.search() },
            )
            if (viewModel.place.inNigeria) StateField(viewModel.place, state.places, required = false)
            Fold("Search by town, year or another country", viewModel.moreOpen, { viewModel.moreOpen = !viewModel.moreOpen }) {
                CountryField(viewModel.place, state.countries)
                if (viewModel.place.inNigeria) LgaField(viewModel.place, state.places)
                TownField(viewModel.place)
                YearField(viewModel.year, { viewModel.year = it }, "A year you were there", placeholder = "2009")
            }
            FormError(viewModel.formError)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                PrimaryButton("Search", { focus.clearFocus(); viewModel.search() }, busy = state.searching)
                if (state.searched == null) TextAction("Add a school yourself", { app.navigator.push(Route.AddSchool()) })
            }
        }

        Box(Modifier.intoViewAboveTabBar(results)) {
            val searched = state.searched
            when {
                searched == null -> Unit
                state.refused != null -> Panel { FormError(state.refused) }
                state.results.isNullOrEmpty() -> Panel {
                    EmptyState(Icons.Search, "No school matches", "Try fewer words, another spelling or no LGA. If your school is not here yet, add it.") {
                        PrimaryButton("Add your school", { app.navigator.push(Route.AddSchool(prefillOf(searched))) })
                    }
                }
                else -> Results(searched, state.results)
            }
        }
    }
}

@Composable
private fun Results(searched: SchoolSearch, results: List<SchoolResult>) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    Panel {
        PanelTitle(foundText(results.size), if (results.size >= SEARCH_LIMIT) FOUND_MORE else null)
        Rows(results) { school ->
            SchoolResultRow(school, searched.year, app.platform.countryNames) {
                app.navigator.push(Route.School(school.slug, year = searched.year))
            }
        }
        HorizontalDivider(color = colors.line)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Not one of these? ", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            TextAction("Add your school", { app.navigator.push(Route.AddSchool(prefillOf(searched))) })
        }
    }
}

/** Changes at the member's schools waiting for their answer, each with the school it is at and Yes and No. */
@Composable
private fun Questions(state: FindYourSetState, viewModel: FindYourSetViewModel) {
    val app = LocalApp.current
    val now = rememberNow()
    Panel {
        PanelTitle(
            "Waiting for your answer",
            "Members of your schools suggested these changes. Say Yes if one is right, or No if it is not. Answers are counted, and nobody is named.",
        )
        Rows(state.questions) { change ->
            ChangeView(
                change,
                app.platform.countryNames,
                now,
                onAct = { viewModel.answer(change, it) },
                modifier = Modifier.padding(vertical = 6.dp),
                atSchool = true,
                onOpenSchool = { app.navigator.push(Route.SchoolHistory(change.school.slug)) },
                busy = state.answering == change.id,
                refusal = state.answerRefusal?.takeIf { it.first == change.id }?.second,
            )
        }
    }
}

/** One row per school the member added: their years, how many from their set and their years are here, and who they are. */
@Composable
private fun YourSchools(schools: List<MySchool>, circles: List<Circle>) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PanelTitle("Your schools") }
            if (circles.isNotEmpty()) {
                Text(
                    "Your circles",
                    Modifier
                        .clip(Radii.control)
                        .clickable(role = Role.Button) { app.navigator.push(Route.Circles) }
                        .heightIn(min = 44.dp)
                        .wrapContentHeight(Alignment.CenterVertically)
                        .padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accentStrong,
                )
            }
        }
        Rows(schools) { school ->
            val action = if (school.entry.findable == FINDABLE_ONLY_ME) "See how to find them" else "See who’s here"
            // The whole row opens the school, a big target for a thumb; it ends with what the web's link says.
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(Radii.control)
                    .clickable(role = Role.Button, onClickLabel = action) { app.navigator.push(Route.School(school.slug)) }
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(school.name, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                Text(
                    listOfNotNull(
                        kindLabel(school.kind),
                        school.place?.let { placeText(it, app.platform.countryNames) },
                        yearsText(school.entry),
                        if (school.operating == "closed") closedText(school.closedYear) else null,
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                Spacer(Modifier.height(6.dp))
                school.set?.let { Count("${yourSetsText(setsNamed(school.entry), capital = true)}:", peopleText(it)) }
                Count("Around your years:", peopleText(school.years))
                Text(
                    action,
                    Modifier.heightIn(min = 32.dp).wrapContentHeight(Alignment.CenterVertically),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accentStrong,
                )
            }
            // Its circles the member is in (ADR 0053), their set's first.
            val here = circlesAt(circles, school.slug).filter { it.joined }
            if (here.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (circle in here) {
                        val label = if (circle.kind == CIRCLE_SET) "Your ${circle.year} set’s circle" else "All-years circle"
                        Row(
                            Modifier
                                .clip(Radii.control)
                                .clickable(role = Role.Button) { app.navigator.push(Route.Circle(circle.id)) }
                                .semantics(mergeDescendants = true) { contentDescription = "$label at ${school.name}" }
                                .heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Lock, null, Modifier.size(14.dp), tint = colors.accentStrong)
                            Spacer(Modifier.width(4.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.accentStrong)
                        }
                    }
                }
            }
        }
        Hint("Counts leave you out, and say “a few” for one or two people. Only members who added a school themselves are counted.")
    }
}

/** "Your 2009 set: A few people": what is counted, quieter, then how many. */
@Composable
private fun Count(what: String, people: String) {
    val colors = HeyNaija.colors
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colors.muted)) { append(what) }
            append(" ")
            append(people)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = colors.ink,
    )
}

/** Nothing to show yet: an icon, a title, a line, and what to do (the web's EmptyState). */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, action: (@Composable () -> Unit)? = null) {
    val colors = HeyNaija.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(48.dp).clip(Radii.card).background(colors.panel).border(1.dp, colors.line, Radii.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = colors.accentStrong)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            action()
        }
    }
}

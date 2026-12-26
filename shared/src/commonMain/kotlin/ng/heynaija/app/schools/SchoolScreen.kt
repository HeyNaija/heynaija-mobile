package ng.heynaija.app.schools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import ng.heynaija.app.api.FINDABLE_YEARS
import ng.heynaija.app.api.MySchool
import ng.heynaija.app.api.People
import ng.heynaija.app.api.SchoolEntry
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.circles.CircleMark
import ng.heynaija.app.circles.circleMembersText
import ng.heynaija.app.circles.circleShortName
import ng.heynaija.app.circles.circlesAt
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.WholeTabBarAtTop
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Confirm
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar

// A school's page (the web's /schools/<slug>, ADR 0050 to 0052): its names and
// places over the years, how many have added it, and your years there; if it is
// yours, who from your years you can see; and, under About this school, the ways to
// correct it: Suggest a change, History, Same school as another? and Report this school.

data class SchoolScreenState(
    val school: SchoolPage? = null,
    /** Your counts here (your set, your years), while you chose Only me. */
    val counts: MySchool? = null,
    /** Your lists, a few people each, while you let anyone see you here. */
    val lists: List<SchoolListState> = emptyList(),
    /** The member's circles at this school (ADR 0053 in the web repository), its set's first. */
    val circles: List<Circle> = emptyList(),
    val loaded: Boolean = false,
    val failed: Boolean = false,
    val closed: String? = null,
    val missing: Boolean = false,
    /** Just added, here or from Add a school: the page opens on what that gave them (ADR 0055). */
    val added: Boolean = false,
    /** "I don't know this person" was just used on them: the page offers Undo. */
    val justHid: String? = null,
    /** Someone hidden shows again. */
    val shown: Boolean = false,
    /** "Let my years find me" just went through. */
    val found: Boolean = false,
    val hiding: Set<String> = emptySet(),
    /** A show, an undo or "Let my years find me" is on its way. */
    val working: Boolean = false,
    val saving: Boolean = false,
    val entryError: String? = null,
    /** What another screen left to say here: a report sent, or back from a merge. */
    val note: String? = null,
    /** "This isn't my school" is on its way, or the API's words when it refused. */
    val movingBack: Boolean = false,
    val moveError: String? = null,
)

/** Said on the school a member goes back to with "This isn't my school". */
const val MOVED_BACK_TEXT = "You are back at this school, with your years and choices as they were."

/** Said on the school's page after Report this school. */
const val REPORTED_TEXT = "Your report went to site moderators. Nobody at the school is told who sent it."

class SchoolViewModel(private val app: AppState, private val slug: String, private val year: Int?, added: Boolean, private val typed: SchoolEntry? = null) : ViewModel() {
    private val _state = MutableStateFlow(SchoolScreenState(added = added, note = app.schoolChanges.takeNote(NoteAt.school(slug))?.text))
    val state: StateFlow<SchoolScreenState> = _state.asStateFlow()

    /** "Were you here?": the entry form of a school that is not theirs yet, kept here so it stays as typed. */
    val years = YearsForm()
    private var filled = false

    /** People whose follow is on its way. */
    private val following = mutableSetOf<String>()

    /** Follows and hides run in the app's scope, so leaving the screen does not cut one off. */
    private val calls: CoroutineScope get() = app.scope

    /** A school changed on another screen: the page is read again when it shows. */
    private var stale = false

    /** The school this one joined, found while another screen was over it: it opens once this one shows. */
    private var joined: String? = null

    init {
        load()
        viewModelScope.launch { app.schoolChanges.changed.collect { if (it !== this@SchoolViewModel) stale = true } }
    }

    private val onPage: Boolean get() = (app.navigator.page.route as? Route.School)?.slug == slug

    /** Each time the screen shows: a note left for it, and what changed meanwhile. */
    fun shown() {
        joined?.let { merged ->
            joined = null
            app.navigator.replace(Route.School(merged, year, typed = typed))
            return
        }
        app.schoolChanges.takeNote(NoteAt.school(slug))?.let { note -> _state.update { it.copy(note = note.text, added = false) } }
        if (stale && _state.value.loaded) {
            stale = false
            refreshSoon()
        }
    }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                fetch()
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

    /** The school, your lists or counts, all again. It throws if that fails, and what is shown stays. */
    suspend fun fetch() {
        val school = app.api.school(slug)
        // Merged into another school (ADR 0052): its address leads to the one it joined.
        val merged = school.mergedInto
        if (merged != null && merged != slug) {
            if (onPage) app.navigator.replace(Route.School(merged, year, typed = typed)) else joined = merged
            return
        }
        val mine = school.mine
        val (lists, counts, circles) = coroutineScope {
            // Its circles the member is in; the page goes on without them if they don't load.
            val circles = async { if (mine == null) emptyList() else runCatching { circlesAt(app.api.circles(), school.slug) }.getOrDefault(emptyList()) }
            val counts = async {
                if (mine?.findable == FINDABLE_ONLY_ME) runCatching { app.api.mySchools().firstOrNull { it.slug == school.slug } }.getOrNull() else null
            }
            val lists = if (mine == null || mine.findable == FINDABLE_ONLY_ME) emptyList()
            else peopleListsFor(mine.leftEarly, mine.findable, mine.setYear)
                .map { list -> async { schoolListAnswer(list) { app.api.schoolPeople(school.slug, list, FIRST_FEW) } } }
                .awaitAll()
            Triple(lists, counts.await(), circles.await())
        }
        if (!filled) {
            if (mine == null) years.startFrom(typed, year)
            filled = true
        }
        _state.update { it.copy(school = school, lists = lists, counts = counts, circles = circles, loaded = true, failed = false) }
    }

    /** The page again after a hide or a show, while the screen is still there; what is shown stays if it fails. */
    private fun refreshSoon() {
        viewModelScope.launch { runCatching { fetch() } }
    }

    /** Follows or unfollows [handle] at once, in every list here; back as it was if the API says no. */
    fun toggleFollow(handle: String) {
        if (handle in following) return
        val person = _state.value.lists.firstNotNullOfOrNull { l -> l.members.firstOrNull { it.handle == handle } } ?: return
        val on = !person.viewerFollows
        following += handle
        mark(handle, on)
        calls.launch {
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

    private fun mark(handle: String, on: Boolean) = _state.update { state ->
        state.copy(lists = state.lists.map { l -> l.copy(members = l.members.map { if (it.handle == handle) it.copy(viewerFollows = on) else it }) })
    }

    /** "I don't know this person": off your lists here at once, with Undo. Nobody is told. */
    fun hide(handle: String) {
        if (handle in _state.value.hiding) return
        _state.update { it.copy(hiding = it.hiding + handle) }
        calls.launch {
            try {
                try {
                    app.api.hideSchoolPerson(slug, handle)
                } catch (e: ApiException) {
                    // 404: they are not in your lists any more: the same as done.
                    if (e.status != 404) throw e
                }
                _state.update { s ->
                    s.copy(
                        justHid = handle,
                        shown = false,
                        lists = s.lists.map { l -> l.copy(members = l.members.filter { it.handle != handle }, total = l.total?.let { (it - 1).coerceAtLeast(0) }) },
                    )
                }
                refreshSoon()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                _state.update { it.copy(hiding = it.hiding - handle) }
            }
        }
    }

    /** Undo after a hide: [handle] shows again. */
    fun undo() { show(_state.value.justHid ?: return) }

    /** "Show them all again": everyone you hid here. */
    fun showAll() = show(null)

    private fun show(handle: String?) {
        if (_state.value.working) return
        _state.update { it.copy(working = true) }
        calls.launch {
            try {
                try {
                    app.api.showSchoolPeople(slug, handle)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                }
                _state.update { it.copy(justHid = null, shown = true) }
                refreshSoon()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.say(reasonOf(e) ?: "That did not go through.")
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }

    /** "Let my years find me": your years stay as they are, and people from your years who did the same see you, as you see them. */
    fun letMyYearsFindMe() {
        val mine = _state.value.school?.mine ?: return
        if (_state.value.working) return
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            try {
                // Who is who is left out, so it stays as it is.
                app.api.setSchoolEntry(slug, mine.copy(findable = FINDABLE_YEARS, knownAs = null, classOrCourse = null))
                app.schoolChanges.changed(from = this@SchoolViewModel)
                _state.update { it.copy(found = true, added = false) }
                fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.say(entrySaveWords(e))
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }

    /**
     * The entry form: adds the school to theirs. The page then starts again from the top
     * with what that gave them, and the form is gone.
     */
    fun add() {
        if (_state.value.saving) return
        val school = _state.value.school ?: return
        val entry = years.entryFor(school)
        if (entry == null) {
            _state.update { it.copy(entryError = years.problem()) }
            return
        }
        _state.update { it.copy(saving = true, entryError = null) }
        viewModelScope.launch {
            try {
                app.api.setSchoolEntry(slug, entry)
                app.schoolChanges.changed(from = this@SchoolViewModel)
                app.navigator.closeUnder { it is Route.AddSchool }
                // If the page can't be read again just now, it still shows as theirs: it is.
                runCatching { fetch() }.onFailure { _state.update { s -> s.copy(school = s.school?.copy(mine = entry)) } }
                _state.update { it.copy(saving = false, added = true, found = false, note = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, entryError = entrySaveWords(e)) }
            }
        }
    }

    /**
     * "This isn't my school" (ADR 0052): a member a merge moved here goes back to the
     * school they added, alone, and its page opens in place of this one.
     */
    fun notMine() {
        if (_state.value.movingBack) return
        _state.update { it.copy(movingBack = true, moveError = null) }
        viewModelScope.launch {
            try {
                val back = app.api.notMySchool(slug)
                app.schoolChanges.changed(note = MOVED_BACK_TEXT, at = NoteAt.school(back), from = this@SchoolViewModel)
                app.navigator.replace(Route.School(back))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(movingBack = false, moveError = changeRefusal(e, "Could not move you back. Go back and try again.")) }
            }
        }
    }

    fun dismissNote() = _state.update { it.copy(note = null) }
}

@Composable
fun SchoolScreen(route: Route.School) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "school-${route.slug}") { SchoolViewModel(app, route.slug, route.year, route.added, route.typed) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.shown() }
    val school = state.school
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(school?.name ?: "School", onBack = { app.navigator.pop() })
        when {
            state.missing -> Problem("This school does not exist.", onRetry = null)
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            school == null && state.failed -> Problem("This school could not be loaded. Check your connection and try again.", viewModel::load)
            school == null -> Loading()
            else -> PullToRefresh({ viewModel.fetch() }) { SchoolPageContent(school, state, viewModel) }
        }
    }
}

@Composable
private fun SchoolPageContent(school: SchoolPage, state: SchoolScreenState, viewModel: SchoolViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val countries = app.platform.countryNames
    // A note left by another screen (a report sent, a change made) sits at the top: bring it into view.
    val scroll = rememberScrollState()
    WholeTabBarAtTop(scroll)
    LaunchedEffect(state.note) { if (state.note != null) scroll.animateScrollTo(0) }
    // Just added: the form is gone, so the page starts again from the top.
    LaunchedEffect(state.added) { if (state.added) scroll.scrollTo(0) }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(ListGutter),
    ) {
        // The web's page intro: Find your set · its kind, its name, and where it is.
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Find your set · ${kindLabel(school.kind)}", style = MaterialTheme.typography.labelMedium, color = colors.muted)
            Text(school.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
            val where = listOfNotNull(school.place?.let { placeText(it, countries) }, if (school.operating == "closed") closedText(school.closedYear) else null)
                .filter { it.isNotBlank() }
            if (where.isNotEmpty()) Text(where.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }

        val mine = school.mine
        if (state.added && mine != null) Welcome(mine, state.circles)
        state.note?.takeIf { it != MOVED_BACK_TEXT || mine != null }?.let { Note(it) }

        if (mine != null) {
            mine.mergedFrom?.let { from -> MovedHere(from.name, state, viewModel) }
            YourYears(school.slug, mine)
            CirclesHere(state.circles, onlyMe = mine.findable == FINDABLE_ONLY_ME)
            PeopleHere(school, mine, state, viewModel)
        } else {
            val focus = LocalFocusManager.current
            Panel {
                PanelTitle(
                    "Were you here?",
                    if (school.people == People.None) "Nobody has added it yet. Add your years, and others from your set will find you here."
                    else "${peopleText(school.people)} added it. Add your years to see who from your set is here.",
                )
                EntryFields(school, viewModel.years)
                PrimaryButton(if (state.saving) "Adding…" else "Add to my schools", { focus.clearFocus(); viewModel.add() }, busy = state.saving)
                FormError(state.entryError)
            }
        }

        MembersHere(school)
        AboutThisSchool(school)
    }
}

/**
 * Who's here, on one of your schools: each of your lists with its first few people
 * and a way to all of them; or, while you chose Only me, how many there are and the
 * one button that lets your years find you.
 */
@Composable
private fun PeopleHere(school: SchoolPage, mine: SchoolEntry, state: SchoolScreenState, viewModel: SchoolViewModel) {
    val app = LocalApp.current
    // Your sets: the year you finished, or the one you picked, and your other set if any (ADR 0051).
    val sets = setsNamed(mine)
    Panel {
        PanelTitle("Who’s here", "You and the people here see each other, or neither does.")
        if (state.found) Note("Your years can find you here now, and you see the people from your years who chose the same.")
        if (mine.findable == FINDABLE_ONLY_ME) {
            val counts = state.counts
            Text(
                onlyMeText(counts?.set, counts?.years ?: People.None, sets),
                style = MaterialTheme.typography.bodyLarge,
                color = HeyNaija.colors.ink,
            )
            PrimaryButton("Let my years find me", viewModel::letMyYearsFindMe, busy = state.working)
            Hint("Members who were here in any of your years see you once they do the same. You can change this under Your years here.")
        } else {
            HiddenNotices(mine.hidden, state.justHid, state.shown, state.working, viewModel::undo, viewModel::showAll)
            for (answer in state.lists) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        peopleListTitle(answer.list, sets),
                        Modifier.padding(top = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = HeyNaija.colors.ink,
                    )
                    Hint(peopleListHint(answer.list, sets))
                    when {
                        answer.busy -> Hint(LISTS_BUSY)
                        answer.refused -> Hint(emptyPeopleText(answer.list, sets))
                        else -> {
                            PeopleRows(
                                answer.members,
                                answer.list,
                                sets,
                                state.hiding,
                                onOpen = { app.navigator.push(Route.Profile(it)) },
                                onFollow = viewModel::toggleFollow,
                                onHide = viewModel::hide,
                            )
                            if (answer.cursor != null) {
                                SecondaryButton(
                                    seeAllText(answer.list, answer.total, sets),
                                    { app.navigator.push(Route.SchoolPeople(school.slug, answer.list)) },
                                    Modifier.fillMaxWidth().padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Just added: the member's set, how many are in its circle, and the way in (ADR 0055). Read out as it appears. */
@Composable
private fun Welcome(entry: SchoolEntry, circles: List<Circle>) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    // Their set's circle first (circlesAt), the one for all years when they have no set.
    val circle = circles.firstOrNull { it.joined }
    val set = circle?.kind == CIRCLE_SET
    val (title, detail) = welcomeText(entry, circle?.let { it.members - 1 }, set)
    Panel {
        Column(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = colors.ink)
            Text(detail, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
        }
        if (circle != null) {
            PrimaryButton(if (set) "Open your set’s circle" else "Open the circle", { app.navigator.push(Route.Circle(circle.id)) }, Modifier.fillMaxWidth())
        }
    }
}

/** Their years at the school in a line, who can find them, and Change, which opens their own screen. */
@Composable
private fun YourYears(slug: String, entry: SchoolEntry) {
    val navigator = LocalApp.current.navigator
    val colors = HeyNaija.colors
    val known = whoIsWhoText(entry.knownAs, entry.classOrCourse)
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Your years here", Modifier.semantics { heading() }, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                Text(listOfNotNull(yearsText(entry), setsText(entry)).joinToString(" · "), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(findableText(entry.findable), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                if (known != null) Text("At school: $known", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                // What people recognise them by, asked once anyone can see them.
                else if (entry.findable != FINDABLE_ONLY_ME) {
                    TextAction("Add the name you went by", { navigator.push(Route.SchoolYears(slug, known = true)) })
                }
            }
            SecondaryButton("Change", { navigator.push(Route.SchoolYears(slug)) }, Modifier.semantics { contentDescription = "Change your years here" })
        }
    }
}

/** "You were moved here": a merge brought the member's school into this one, and they can go back to it. */
@Composable
private fun MovedHere(fromName: String, state: SchoolScreenState, viewModel: SchoolViewModel) {
    var confirming by remember { mutableStateOf(false) }
    Panel {
        PanelTitle("You were moved here")
        Text(
            "You added “$fromName”. Members found it was the same school as this one, so you were moved here with your years and choices.",
            style = MaterialTheme.typography.bodyLarge,
            color = HeyNaija.colors.ink,
        )
        Hint("If it is a different school, go back to it. Only you move, and it comes back to the list with its own names and places.")
        SecondaryButton("This isn’t my school", { confirming = true }, enabled = !state.movingBack)
        FormError(state.moveError)
    }
    if (confirming) {
        Confirm(
            title = "Go back to “$fromName”?",
            text = "It comes back to the list with its own names and places, and is on your list again with your years and choices. Nobody else moves.",
            action = "Go back",
            onConfirm = { confirming = false; viewModel.notMine() },
            onDismiss = { confirming = false },
            danger = false,
        )
    }
}

/** How many members have added it, and the sets big enough to show. */
@Composable
private fun MembersHere(school: SchoolPage) {
    Panel {
        PanelTitle("Members from this school")
        Text(membersText(school.people, school.mine != null), style = MaterialTheme.typography.bodyLarge, color = HeyNaija.colors.ink)
        if (school.sets.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (set in school.sets) Chip("${set.year} set · ${grouped(set.people)} people")
            }
        }
        Hint("A set is listed once 3 people from it have added the school. Counts leave you out.")
    }
}

/** Its names and places over the years, as members gave them. */
@Composable
private fun AboutThisSchool(school: SchoolPage) {
    val app = LocalApp.current
    val countries = app.platform.countryNames
    val names = school.names.size > 1 || school.names.any { it.fromYear != null || it.toYear != null }
    val places = school.places.ifEmpty { listOfNotNull(school.place) }
    Panel {
        PanelTitle("About this school")
        if (names) About("Names", school.names.map { listOfNotNull(it.name, spanText(it.fromYear, it.toYear)).joinToString(" · ") })
        if (school.shortForms.isNotEmpty()) About("Also called", listOf(school.shortForms.joinToString(", ") { it.name }))
        if (places.isNotEmpty()) About(if (places.size > 1) "Places" else "Place", places.map { placeLine(it, countries) })
        aboutYearsText(school.openedYear, school.operating, school.closedYear)?.let { About("Years", listOf(it)) }
        if (school.locked) LockedLine(LOCKED_TEXT)
        CorrectThisSchool(school)
    }
}

/** The ways to correct a school (ADR 0052), under what it says about itself. */
@Composable
private fun CorrectThisSchool(school: SchoolPage) {
    val navigator = LocalApp.current.navigator
    val colors = HeyNaija.colors
    HorizontalDivider(color = colors.line)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        TextAction("Suggest a change", { navigator.push(Route.SuggestSchoolChange(school.slug)) })
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .clip(Radii.control)
                .clickable(role = Role.Button) { navigator.push(Route.SchoolHistory(school.slug)) }
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("History", style = MaterialTheme.typography.labelLarge, color = colors.accentStrong)
            if (school.waiting > 0) Chip("${school.waiting} waiting")
        }
        TextAction("Same school as another?", { navigator.push(Route.SameSchool(school.slug)) })
        TextAction("Report this school", { navigator.push(Route.ReportSchool(school.slug)) })
    }
}

@Composable
private fun About(term: String, lines: List<String>) {
    val colors = HeyNaija.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(term, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        for (line in lines) Text(line, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
    }
}

/** The member's circles at this school (ADR 0053 in the web repository), or why they are in none of them. */
@Composable
private fun CirclesHere(circles: List<Circle>, onlyMe: Boolean) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    Panel {
        PanelTitle("Your circles here")
        if (circles.isEmpty()) {
            Hint(
                if (onlyMe) "You chose Only me here, so you’re in none of its circles. Choose My years to join your set’s circle."
                else "You’re in none of its circles.",
            )
        }
        for (circle in circles) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(Radii.control)
                    .clickable { app.navigator.push(Route.Circle(circle.id)) }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleMark(36.dp, small = true)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(circleShortName(circle), style = MaterialTheme.typography.titleSmall, color = colors.ink)
                    Text(
                        if (circle.joined) circleMembersText(circle.members) else "You left it",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            }
        }
        Hint("Only the people in a circle see what is posted there.")
    }
}

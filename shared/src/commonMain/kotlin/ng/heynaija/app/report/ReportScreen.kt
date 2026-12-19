package ng.heynaija.app.report

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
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
import ng.heynaija.app.api.CONCERN_REASONS
import ng.heynaija.app.api.NEEDS_LABEL_REASON
import ng.heynaija.app.api.REPORT_REASONS
import ng.heynaija.app.api.SCHOOL_REPORT_REASONS
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.nav.Route
import ng.heynaija.app.reasonOf
import ng.heynaija.app.schools.NoteAt
import ng.heynaija.app.schools.REPORTED_TEXT
import ng.heynaija.app.schools.closedWords
import ng.heynaija.app.schools.kindLabel
import ng.heynaija.app.schools.placeText
import ng.heynaija.app.schools.refusalWords
import ng.heynaija.app.schools.schoolMissing
import ng.heynaija.app.schools.schoolsClosed
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar

/** Reporting a post or a member to the moderators, with the web's reasons. */
@Composable
fun ReportScreen(target: Pair<String, String>, what: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val colors = HeyNaija.colors
    var reason by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // "Not marked sensitive" fits only a post, while marking is switched on (ADR 0020).
    val reasons = if (target.first == "postId" && app.me?.has("adultLabels") == true) {
        REPORT_REASONS.dropLast(1) + NEEDS_LABEL_REASON + REPORT_REASONS.last()
    } else {
        REPORT_REASONS
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Report", onBack = { app.navigator.pop() }, backIcon = Icons.Close)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("What is wrong with $what?", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text("A moderator reads every report. The person you report is not told who sent it.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            Column {
                for ((key, label) in reasons) {
                    Row(Modifier.fillMaxWidth().clickable { reason = key }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(reason == key, { reason = key }, colors = RadioButtonDefaults.colors(selectedColor = colors.accent))
                        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    }
                }
            }
            Field(details, { if (it.length <= 500) details = it }, "Anything else the moderators should know (optional)", singleLine = false, minLines = 3)
            error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.danger) }
            PrimaryButton("Send report", {
                val chosen = reason ?: return@PrimaryButton
                busy = true
                error = null
                scope.launch {
                    try {
                        app.api.report(target, chosen, details.trim())
                        app.say("Thanks. A moderator will look at your report.")
                        app.navigator.pop()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = reasonOf(e) ?: "Your report did not go through. Try again."
                    } finally {
                        busy = false
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = reason != null, busy = busy)
        }
    }
}

/**
 * Report a safety concern, from Settings: what a member saw or what happened to
 * them, about no one post or account (the web's /report). It stays in the app, as
 * Google Play's Child Safety Standards ask; only the people who handle safety read it.
 */
@Composable
fun ReportConcernScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val colors = HeyNaija.colors
    var reason by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Report a safety concern", onBack = { app.navigator.pop() }, backIcon = Icons.Close)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Tell the people who handle safety about something you saw on HeyNaija or something that happened to you or someone you know, above all anything that puts a child at risk. Only they read it, and the people you name are not told who sent it.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            if (app.me == null) {
                // Signing in comes straight back here.
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Sign in to send a report", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Text(
                            "Not a member? Write to contact@heynaija.ng with a link to what you saw. Never send a picture or video of a child.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton("Sign in", { app.navigator.push(Route.SignIn) }, Modifier.weight(1f))
                            SecondaryButton("Join HeyNaija", { app.navigator.push(Route.SignUp()) }, Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Text("What is it about?", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Column {
                    for ((key, label) in CONCERN_REASONS) {
                        Row(Modifier.fillMaxWidth().clickable { reason = key }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(reason == key, { reason = key }, colors = RadioButtonDefaults.colors(selectedColor = colors.accent))
                            Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                        }
                    }
                }
                Field(details, { if (it.length <= 1000) details = it }, "What happened?", singleLine = false, minLines = 5)
                Text(
                    "Say where you saw it and who was involved, with links to any posts or accounts. Never send a picture or video of a child: a link is enough for us to find it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.danger) }
                PrimaryButton("Send report", {
                    val chosen = reason ?: return@PrimaryButton
                    if (details.trim().length < 10) {
                        error = "Tell us what happened (at least 10 characters)."
                        return@PrimaryButton
                    }
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            app.api.reportConcern(chosen, details.trim())
                            app.say("Thanks. The people who handle safety will look at it.")
                            app.navigator.pop()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = reasonOf(e) ?: "Your report did not go through. Try again."
                        } finally {
                            busy = false
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = reason != null && details.isNotBlank(), busy = busy)
            }
            Text(
                "Something not working, or an idea? Tell us on the ideas board",
                Modifier.clickable { app.openLink("/ideas") }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = colors.accentStrong,
            )
            Text(
                "If a child is in danger now, call the police first: in Nigeria, 112.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Text(
                "Our child safety standards",
                Modifier.clickable { app.openLink("/child-safety") }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = colors.accentStrong,
            )
        }
    }
}

/** Report this school (Find your set, ADR 0052): what it is, and where the form is on its way. */
data class ReportSchoolState(
    val school: SchoolPage? = null,
    val failed: Boolean = false,
    val closed: String? = null,
    val missing: Boolean = false,
    val sending: Boolean = false,
    val error: String? = null,
)

class ReportSchoolViewModel(private val app: AppState, private val slug: String) : ViewModel() {
    private val _state = MutableStateFlow(ReportSchoolState())
    val state: StateFlow<ReportSchoolState> = _state.asStateFlow()

    var reason by mutableStateOf<String?>(null)
    var details by mutableStateOf("")

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                val school = app.api.school(slug)
                // A school merged into another is reported there.
                val merged = school.mergedInto
                if (merged != null && merged != slug) {
                    if ((app.navigator.page.route as? Route.ReportSchool)?.slug == slug) app.navigator.replace(Route.ReportSchool(merged))
                    return@launch
                }
                _state.update { it.copy(school = school) }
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

    /** Sends the report to site moderators, then shows the school's page with a note. */
    fun send() {
        val chosen = reason ?: return
        val school = _state.value.school ?: return
        if (_state.value.sending) return
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            try {
                app.api.reportSchool(school.slug, chosen, details.trim())
                app.schoolChanges.changed(note = REPORTED_TEXT, at = NoteAt.school(school.slug), from = this@ReportSchoolViewModel)
                val navigator = app.navigator
                val below = navigator.stack.getOrNull(navigator.stack.lastIndex - 1)?.route
                if (below is Route.School && below.slug == school.slug) navigator.pop() else navigator.replace(Route.School(school.slug))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(sending = false, error = reportSchoolWords(e)) }
            }
        }
    }
}

/** The words for a refused school report, as the web's: "You have reported this school already…" is the API's own. */
fun reportSchoolWords(e: Throwable): String = when {
    e !is ApiException -> "Your report did not go through. Try again."
    e.status == 429 -> "You have sent a lot of reports. Please try again later."
    e.status == 400 -> "Choose a reason and try again."
    e.status == 409 || e.status == 404 -> refusalWords(e, "Could not send the report. Try again in a moment.")
    else -> "Could not send the report. Try again in a moment."
}

@Composable
fun ReportSchoolScreen(route: Route.ReportSchool) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "report-school-${route.slug}") { ReportSchoolViewModel(app, route.slug) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = HeyNaija.colors
    val school = state.school
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Report", onBack = { app.navigator.pop() }, backIcon = Icons.Close)
        when {
            state.missing -> Problem("This school does not exist.", onRetry = null)
            state.closed != null -> Problem(state.closed!!, onRetry = null)
            school == null && state.failed -> Problem("This page could not be loaded. Check your connection and try again.", viewModel::load)
            school == null -> Loading()
            else -> Column(
                Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Report a school", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(
                    "Tell site moderators what is wrong with this school on Find your set. They can lock its details and undo changes. Nobody at the school is told who sent it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                Card {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(school.name, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                        val where = listOfNotNull(kindLabel(school.kind), school.place?.let { placeText(it, app.platform.countryNames) }).filter { it.isNotBlank() }
                        Text(where.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    }
                }
                Text("What is wrong?", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Column(Modifier.selectableGroup()) {
                    for ((key, label) in SCHOOL_REPORT_REASONS) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).selectable(viewModel.reason == key, role = Role.RadioButton) { viewModel.reason = key },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(viewModel.reason == key, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = colors.accent))
                            Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                        }
                    }
                }
                Field(
                    viewModel.details,
                    { if (it.length <= 500) viewModel.details = it },
                    "Anything a moderator should know?",
                    singleLine = false,
                    minLines = 3,
                    optional = true,
                )
                state.error?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = MaterialTheme.typography.bodyMedium, color = colors.danger)
                }
                PrimaryButton(
                    if (state.sending) "Sending…" else "Send report",
                    viewModel::send,
                    Modifier.fillMaxWidth(),
                    enabled = viewModel.reason != null,
                    busy = state.sending,
                )
            }
        }
    }
}

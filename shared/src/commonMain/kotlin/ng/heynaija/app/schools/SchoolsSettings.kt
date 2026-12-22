package ng.heynaija.app.schools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
import ng.heynaija.app.api.MySchool
import ng.heynaija.app.nav.Route
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.MenuRow
import ng.heynaija.app.ui.SectionTitle

// Settings → Schools (the web's Settings section): the schools you added in Find
// your set, and who can find you at each, each a tap from its page.

data class SchoolsSettingsState(
    /** Null until they are in. */
    val schools: List<MySchool>? = null,
    /** Find your set is not open to the member after all: the section goes. */
    val closed: Boolean = false,
)

class SchoolsSettingsViewModel(private val app: AppState) : ViewModel() {
    private val _state = MutableStateFlow(SchoolsSettingsState())
    val state: StateFlow<SchoolsSettingsState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch { app.schoolChanges.changed.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            try {
                val schools = app.api.mySchools()
                _state.update { it.copy(schools = schools) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not open to them: no section, as on the web. Anything else: the Find your set row stays.
                if (schoolsClosed(e)) _state.update { it.copy(closed = true) }
            }
        }
    }
}

/** The section, for members Find your set is open to. */
@Composable
fun SchoolsSettingsSection() {
    val app = LocalApp.current
    if (app.me?.has("findYourSet") != true) return
    val viewModel = viewModel(key = "settings-schools") { SchoolsSettingsViewModel(app) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.closed) return
    val colors = HeyNaija.colors
    SectionTitle("SCHOOLS")
    Card {
        Column {
            val schools = state.schools
            schools?.forEach { school ->
                MenuRow(
                    school.name,
                    Icons.School,
                    detail = "${yearsText(school.entry)} · Who can find you: ${findableLabel(school.entry.findable)}" +
                        (whoIsWhoText(school.entry.knownAs, school.entry.classOrCourse)?.let { "\nAt school: $it" } ?: ""),
                    trailing = { Text("Change", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, color = colors.accentStrong) },
                ) { app.navigator.push(Route.SchoolYears(school.slug)) }
                HorizontalDivider(color = colors.line)
            }
            if (schools != null && schools.isEmpty()) {
                Text(
                    "You have not added a school yet.",
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                HorizontalDivider(color = colors.line)
            }
            MenuRow("Find your set", Icons.Search) { app.navigator.push(Route.Schools) }
        }
    }
    Text(
        "The schools you added in Find your set, and who can find you at each. Nobody sees them on your profile.",
        Modifier.padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.muted,
    )
}

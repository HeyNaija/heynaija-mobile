package ng.heynaija.app.schools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.PlaceState
import ng.heynaija.app.api.SchoolEntry
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.api.SchoolPlaces
import ng.heynaija.app.api.SchoolResult
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.CountryNames
import ng.heynaija.app.theme.Floating
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.FieldLabel
import ng.heynaija.app.ui.Icons

// The pieces Find your set's forms share (apps/web/app/ui/schools in the web
// repository): where a school is, your years and who can find you, and the boxes
// that open a list to choose from, as the web's <select>s do.

/**
 * Where a school is, as a form keeps it: Nigeria and a state, then its LGA and
 * town; or another country and a city. Compose state, so a field typed into keeps
 * every key, and the view model that holds it keeps it on the back stack.
 */
class PlaceForm(country: String? = null, state: String? = null, lga: String? = null, town: String? = null, landmark: String? = null) {
    var country by mutableStateOf(country?.uppercase()?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } } ?: "NG")
        private set
    var state by mutableStateOf(state.orEmpty())
        private set
    var lga by mutableStateOf(lga.orEmpty())
    var town by mutableStateOf(town.orEmpty())
    var landmark by mutableStateOf(landmark.orEmpty())

    val inNigeria: Boolean get() = country == "NG"

    /** Another country: its state and LGA go, as the web's form clears them. */
    fun chooseCountry(code: String) {
        country = code
        state = ""
        lga = ""
    }

    /** Another state: its LGA goes. */
    fun chooseState(slug: String) {
        state = slug
        lga = ""
    }

    /** Once the lists are in: a country, state or LGA from a link that is not one of them is left out. */
    fun keepKnown(places: SchoolPlaces) {
        if (country != "NG" && country !in places.countries) chooseCountry("NG")
        val chosen = places.states.firstOrNull { it.slug == state }
        if (chosen == null) chooseState("") else if (lga.isNotEmpty() && chosen.lgas.none { it.slug == lga }) lga = ""
    }

    fun stateOf(places: SchoolPlaces?): PlaceState? = places?.states?.firstOrNull { it.slug == state }
}

/** Your years at a school and who can find you there, as a form keeps them. A new school starts on [DEFAULT_FINDABLE] (ADR 0055). */
class YearsForm(startYear: String = "", endYear: String = "", leftEarly: Boolean = false, findable: String = DEFAULT_FINDABLE, siteId: String = "") {
    var startYear by mutableStateOf(startYear)
    var endYear by mutableStateOf(endYear)
    var leftEarly by mutableStateOf(leftEarly)
    var findable by mutableStateOf(findable)
    /** Which of a school's places they went to; empty for Not sure. */
    var siteId by mutableStateOf(siteId)
    /** Who is who (ADR 0051), on a school's own page only: the name they went by, and their class or course. */
    var knownAs by mutableStateOf("")
    var classOrCourse by mutableStateOf("")
    /** Your set, if it isn't the year you finished (ADR 0051): empty for the year you finished. */
    var setYear by mutableStateOf("")
    /** Your other set (ADR 0051), for someone who repeated a class or spent an extra year: empty for none. */
    var otherSetYear by mutableStateOf("")
    /** "Left early, repeated a class or in two sets?" is open: after a tap, or when the entry says one of them. */
    var moreOpen by mutableStateOf(leftEarly)
    /** "How people there knew you" is open, likewise. */
    var knownOpen by mutableStateOf(false)

    /** What is wrong with the set field before it can go, or null. */
    fun setProblem(): String? = if (setYear.isNotBlank() && yearOf(setYear) == null) SET_YEAR_NEEDED else null

    /** What is wrong with the other set's field before it can go, or null. */
    fun otherSetProblem(): String? = if (otherSetYear.isNotBlank() && yearOf(otherSetYear) == null) OTHER_SET_YEAR_NEEDED else null

    /**
     * The entry to send, or null when either year, or either set, is not one. With
     * [whoIsWho], the two who is who fields go too, blank to empty them; without, they
     * are left as they are. Both sets always go: empty clears them.
     */
    fun entry(whoIsWho: Boolean = false): SchoolEntry? {
        val start = yearOf(startYear) ?: return null
        val end = yearOf(endYear) ?: return null
        if (setProblem() != null || otherSetProblem() != null) return null
        return SchoolEntry(
            start,
            end,
            leftEarly,
            siteId.ifEmpty { null },
            findable,
            knownAs = if (whoIsWho) knownAs.trim() else null,
            classOrCourse = if (whoIsWho) classOrCourse.trim() else null,
            setYear = yearOf(setYear),
            otherSetYear = yearOf(otherSetYear),
            sendSets = true,
        )
    }

    /** [entry] with who is who, for [school]: a place that is not one of its places is left out. */
    fun entryFor(school: SchoolPage): SchoolEntry? {
        val entry = entry(whoIsWho = true) ?: return null
        return if (entry.siteId != null && school.places.none { it.id == entry.siteId }) entry.copy(siteId = null) else entry
    }

    /** Why [entry] is null, in words. */
    fun problem(): String = setProblem() ?: otherSetProblem() ?: YEARS_NEEDED

    fun fill(entry: SchoolEntry) {
        startYear = entry.startYear.toString()
        endYear = entry.endYear.toString()
        leftEarly = entry.leftEarly
        findable = entry.findable
        siteId = entry.siteId.orEmpty()
        knownAs = entry.knownAs.orEmpty()
        classOrCourse = entry.classOrCourse.orEmpty()
        setYear = entry.setYear?.toString().orEmpty()
        otherSetYear = entry.otherSetYear?.toString().orEmpty()
        moreOpen = entry.leftEarly || entry.setYear != null || entry.otherSetYear != null
        knownOpen = !entry.knownAs.isNullOrEmpty() || !entry.classOrCourse.isNullOrEmpty()
    }
}

/**
 * A school that is not theirs yet: its form starts from what they [typed] on Add a school,
 * so nothing is typed twice and Only me stays Only me, or from the [year] searched for.
 */
fun YearsForm.startFrom(typed: SchoolEntry?, year: Int?) {
    if (typed != null) fill(typed)
    else if (year != null && endYear.isEmpty()) endYear = year.toString()
}

/** A panel of a page, as the web's `content-panel`: a card with room inside. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** A panel's heading, and the line under it. */
@Composable
fun PanelTitle(title: String, hint: String? = null) {
    val colors = HeyNaija.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.ink)
        if (hint != null) Hint(hint)
    }
}

/** A quiet line that says what a field or a section is for. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = HeyNaija.colors.muted)
}

/** What just happened ("Saved.", "Removed from your schools."): read out by screen readers as it appears. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val colors = HeyNaija.colors
    // The web's `notice`: the soft accent, in the deep brand colour.
    Row(
        modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .background(colors.accentSoft)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = action == null) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.brandDeep)
        if (action != null) {
            Spacer(Modifier.width(10.dp))
            action()
        }
    }
}

/** An error under a form, read out as it appears. */
@Composable
fun FormError(text: String?) {
    if (text == null) return
    Text(
        text,
        Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        style = MaterialTheme.typography.bodyMedium,
        color = HeyNaija.colors.danger,
    )
}

/** Words that act, in the accent colour: the web's links inside a panel. At least 44 high, for a thumb. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false, description: String? = null) {
    val colors = HeyNaija.colors
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(Radii.control)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        // With a description, that is all a screen reader says: the words shown are not read as well.
        Text(
            text,
            if (description != null) Modifier.clearAndSetSemantics {} else Modifier,
            style = MaterialTheme.typography.labelLarge,
            color = if (danger) colors.danger else colors.accentStrong,
        )
    }
}

/** One of a few choices, with a radio button and, under its name, what it means. Put them in a [ChoiceGroup]. */
@Composable
fun RadioChoice(label: String, selected: Boolean, onClick: () -> Unit, hint: String? = null) {
    val colors = HeyNaija.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = if (hint == null) Alignment.CenterVertically else Alignment.Top,
    ) {
        RadioButton(selected, onClick = null, Modifier.padding(end = 10.dp).size(24.dp), colors = RadioButtonDefaults.colors(selectedColor = colors.accent))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}

/** A set of [RadioChoice]s under a name, which screen readers hear as one group. */
@Composable
fun ChoiceGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label)
        Column(Modifier.selectableGroup(), content = content)
    }
}

/** A box ticked or not, with its words beside it; the whole row takes the tap. */
@Composable
fun CheckChoice(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = HeyNaija.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null, Modifier.padding(end = 10.dp).size(24.dp), colors = CheckboxDefaults.colors(checkedColor = colors.accent, checkmarkColor = colors.accentInk))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
    }
}

/** A year: four digits at most, with the number keys. */
@Composable
fun YearField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: String? = null, optional: Boolean = false) {
    Field(value, { onChange(yearInput(it)) }, label, modifier, placeholder = placeholder, keyboardType = KeyboardType.Number, optional = optional)
}

/**
 * A box that opens a list to choose from, as the web's <select>: it shows the name
 * of what is chosen, or [placeholder]. [none] is a first choice that means nothing in
 * particular ("Any state", "Not sure"), chosen by picking "". Long lists can be
 * searched.
 */
@Composable
fun PickerField(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    none: String? = null,
    optional: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = HeyNaija.colors
    var open by remember { mutableStateOf(false) }
    val chosen = options.firstOrNull { it.first == value }?.second ?: none?.takeIf { value.isEmpty() }
    val shown = chosen ?: placeholder
    Column(modifier) {
        FieldLabel(label, optional)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(Radii.control)
                .background(if (enabled) colors.surface else colors.panel)
                .border(1.dp, colors.lineStrong, Radii.control)
                .clickable(enabled = enabled, role = Role.DropdownList, onClickLabel = "Choose") { open = true }
                .semantics(mergeDescendants = true) { contentDescription = "$label: $shown" }
                .padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                shown,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = if (chosen != null && enabled) colors.ink else colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Chevron, null, Modifier.size(18.dp), tint = colors.muted)
        }
    }
    if (open) {
        val all = if (none != null) listOf("" to none) + options else options
        Floating {
            ChoiceDialog(label, all, value, searchable = options.size > 12, onDismiss = { open = false }) {
                open = false
                onPick(it)
            }
        }
    }
}

/** The list a [PickerField] opens: the chosen one ticked, with a search box over a long one. */
@Composable
private fun ChoiceDialog(title: String, options: List<Pair<String, String>>, value: String, searchable: Boolean, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val colors = HeyNaija.colors
    var query by remember { mutableStateOf("") }
    val words = sortKey(query.trim())
    val shown = if (words.isEmpty()) options else options.filter { sortKey(it.second).contains(words) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = options.indexOfFirst { it.first == value }.coerceAtLeast(0).let { (it - 2).coerceAtLeast(0) })
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(Radii.card).background(colors.surface)) {
            Text(
                title,
                Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            if (searchable) {
                OutlinedTextField(
                    query,
                    { query = it },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    placeholder = { Text("Search", color = colors.faint) },
                    leadingIcon = { Icon(Icons.Search, null, Modifier.size(18.dp), tint = colors.muted) },
                    singleLine = true,
                    shape = Radii.control,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.lineStrong,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        cursorColor = colors.accent,
                    ),
                )
            }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = colors.line)
            if (shown.isEmpty()) {
                Text("Nothing matches.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
            LazyColumn(Modifier.weight(1f, fill = false).selectableGroup(), state = list) {
                items(shown, key = { it.first }) { (key, name) ->
                    val selected = key == value
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected, role = Role.RadioButton) { onPick(key) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            name,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) colors.accentStrong else colors.ink,
                        )
                        if (selected) Icon(Icons.Check, null, Modifier.size(18.dp), tint = colors.accentStrong)
                    }
                }
            }
            HorizontalDivider(color = colors.line)
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                }
            }
        }
    }
}

/**
 * Where a school is, on the forms that add or correct one (the web's place-fields.tsx):
 * Nigeria and a state, then its LGA and town; or another country and a city.
 */
@Composable
fun PlaceFields(form: PlaceForm, places: SchoolPlaces?, countries: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CountryField(form, countries)
        if (form.inNigeria) {
            StateField(form, places, required = true)
            LgaField(form, places, optional = true)
        }
        TownField(form)
    }
}

@Composable
fun CountryField(form: PlaceForm, countries: List<Pair<String, String>>) =
    PickerField("Country", form.country, listOf("NG" to "Nigeria") + countries, form::chooseCountry, placeholder = "Nigeria")

@Composable
fun StateField(form: PlaceForm, places: SchoolPlaces?, required: Boolean) = PickerField(
    "State",
    form.state,
    places?.states.orEmpty().map { it.slug to it.name },
    form::chooseState,
    placeholder = if (required) "Choose a state" else "Any state",
    none = if (required) null else "Any state",
    enabled = places != null,
)

/** The LGAs of the state chosen. */
@Composable
fun LgaField(form: PlaceForm, places: SchoolPlaces?, optional: Boolean = false) {
    val chosen = form.stateOf(places)
    PickerField(
        "LGA",
        form.lga,
        chosen?.lgas.orEmpty().map { it.slug to it.name },
        { form.lga = it },
        placeholder = if (chosen != null) "Any LGA" else "Choose a state first",
        none = if (chosen != null) "Any LGA" else null,
        optional = optional,
        enabled = chosen != null,
    )
}

@Composable
fun TownField(form: PlaceForm) = Field(
    form.town,
    { if (it.length <= SCHOOL_TOWN_MAX) form.town = it },
    if (form.inNigeria) "Town or area" else "City or town",
    placeholder = if (form.inNigeria) "Eleyi" else "Accra",
)

/** A landmark near a school, for telling it apart from one with the same name. */
@Composable
fun LandmarkField(form: PlaceForm) = Field(
    form.landmark,
    { if (it.length <= SCHOOL_LANDMARK_MAX) form.landmark = it },
    "Near",
    placeholder = "Opposite the old market",
    optional = true,
    hint = "A landmark that helps others tell it apart from a school with the same name. Never a house address.",
)

/**
 * What fewer people need in these forms, folded under a line that says what it is (the
 * web's `school-more`, ADR 0055), so that a form is only what most people fill in.
 */
@Composable
fun Fold(title: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = HeyNaija.colors
    val turn by animateFloatAsState(if (open) 0f else -90f)
    Column(modifier) {
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .clip(Radii.control)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (open) "Open" else "Closed" }
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Chevron, null, Modifier.size(18.dp).rotate(turn), tint = colors.accentStrong)
            Spacer(Modifier.width(6.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.accentStrong)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

/**
 * Your years at a school and who can find you there (the web's years-fields.tsx), on Add
 * a school and on a school's own screens. Two years and that choice are all most people
 * need; the rest is folded. [whoIsWho]: the school's own screens also ask how people
 * there knew you.
 */
@Composable
fun YearsFields(form: YearsForm, kind: String, whoIsWho: Boolean = false) {
    val secondary = kind == "secondary_school"
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel("Your years")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                YearField(form.startYear, { form.startYear = it }, "Started", Modifier.weight(1f), placeholder = "2003")
                YearField(form.endYear, { form.endYear = it }, "Finished", Modifier.weight(1f), placeholder = "2009")
            }
            Hint(
                if (secondary) "Your set is usually the year you finished: \"2009 set\". Add a secondary school once you have finished there."
                else "The year you finished, or the year you expect to finish.",
            )
            Fold("Left early, repeated a class or in two sets?", form.moreOpen, { form.moreOpen = !form.moreOpen }) {
                CheckChoice("I left before finishing", form.leftEarly) { form.leftEarly = it }
                Field(
                    form.setYear,
                    { form.setYear = yearInput(it) },
                    SET_YEAR_LABEL,
                    placeholder = "2009",
                    keyboardType = KeyboardType.Number,
                    hint = SET_YEAR_HINT,
                )
                Field(
                    form.otherSetYear,
                    { form.otherSetYear = yearInput(it) },
                    OTHER_SET_YEAR_LABEL,
                    placeholder = "2010",
                    keyboardType = KeyboardType.Number,
                    hint = OTHER_SET_YEAR_HINT,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ChoiceGroup("Who can find you here") {
                for (choice in FINDABLE_CHOICES) {
                    RadioChoice(choice.label, form.findable == choice.value, { form.findable = choice.value }, hint = choice.hint)
                }
            }
            Hint("Only members aged 18 and over can add schools or be found. You can change this at any time.")
        }
        if (whoIsWho) {
            Fold("$WHO_IS_WHO_TITLE (optional)", form.knownOpen, { form.knownOpen = !form.knownOpen }) { WhoIsWhoFields(form, kind) }
        }
    }
}

/** [YearsFields] on a school's own screens. A school with more than one place asks which one you went to. */
@Composable
fun EntryFields(school: SchoolPage, years: YearsForm) {
    val countries = LocalApp.current.platform.countryNames
    if (school.places.size > 1) {
        PickerField(
            "Where you went",
            years.siteId,
            school.places.map { place -> place.id to listOfNotNull(placeText(place, countries), spanText(place.fromYear, place.toYear)).joinToString(" · ") },
            { years.siteId = it },
            placeholder = "Not sure",
            none = "Not sure",
        )
    }
    YearsFields(years, school.kind, whoIsWho = true)
}

/** Why your years at a school did not save, in words. */
fun entrySaveWords(e: Exception): String = when {
    schoolsClosed(e) -> closedWords(e)
    e is ApiException && e.status >= 500 -> "Could not save it. Try again in a moment."
    e is ApiException -> refusalWords(e, "Could not save it. Check your years.")
    else -> "Could not save it. Check your connection and try again."
}

/** "How people there knew you" (ADR 0051): the name they went by, and their class or house, or course. The line that opens them says they are optional. */
@Composable
private fun WhoIsWhoFields(form: YearsForm, kind: String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Hint(WHO_IS_WHO_HINT)
        Field(
            form.knownAs,
            { form.knownAs = it.take(WHO_IS_WHO_MAX) },
            "The name you went by",
            hint = "A maiden name or a nickname, if people there knew you by another name.",
        )
        Field(
            form.classOrCourse,
            { form.classOrCourse = it.take(WHO_IS_WHO_MAX) },
            classOrCourseLabel(kind),
            hint = classOrCourseHint(kind),
        )
    }
}

/**
 * A school in search results or in "Is it one of these?": its name and place as
 * they were in [year], how many have added it, and "Yours" on one of the member's.
 */
@Composable
fun SchoolResultRow(school: SchoolResult, year: Int?, countries: CountryNames, onOpen: () -> Unit) {
    val colors = HeyNaija.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .clickable(role = Role.Button, onClickLabel = "Open", onClick = onOpen)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(school.name, style = MaterialTheme.typography.titleSmall, color = colors.ink)
            Text(aboutLine(school.kind, school.place, school.operating, school.closedYear, countries), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            Text(resultPeople(school, year), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
        }
        if (school.mine) {
            Spacer(Modifier.width(10.dp))
            Chip("Yours")
        }
    }
}

/** A small label, as the web's `chip`. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    Text(
        text,
        modifier.clip(Radii.chip).background(colors.panel).border(1.dp, colors.line, Radii.chip).padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium,
        color = colors.ink,
        maxLines = 1,
    )
}

/** Rows with a hairline between them, as the web's `school-results`. */
@Composable
fun <T> Rows(items: List<T>, row: @Composable (T) -> Unit) {
    Column {
        items.forEachIndexed { i, item ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = HeyNaija.colors.line)
            row(item)
        }
    }
}

/**
 * A sentence with the school's History page as a link inside it, "[before] History [after]",
 * which wraps like the rest of the sentence.
 */
@Composable
fun HistoryLine(before: String, after: String, slug: String, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val linkStyle = TextLinkStyles(SpanStyle(color = colors.accentStrong, fontWeight = FontWeight.Medium))
    val text = buildAnnotatedString {
        append(before)
        append(" ")
        withLink(LinkAnnotation.Clickable("history", linkStyle) { app.navigator.push(Route.SchoolHistory(slug)) }) { append("History") }
        append(" ")
        append(after)
    }
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
}

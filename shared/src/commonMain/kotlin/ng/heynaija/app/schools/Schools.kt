package ng.heynaija.app.schools

import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.FINDABLE_ONLY_ME
import ng.heynaija.app.api.FINDABLE_SCHOOL
import ng.heynaija.app.api.FINDABLE_YEARS
import ng.heynaija.app.api.NotificationSchool
import ng.heynaija.app.api.People
import ng.heynaija.app.api.PeopleList
import ng.heynaija.app.api.SchoolEntry
import ng.heynaija.app.api.SchoolPlace
import ng.heynaija.app.api.SchoolResult
import ng.heynaija.app.platform.CountryNames
import ng.heynaija.app.platform.of
import kotlinx.serialization.json.JsonPrimitive

// Find your set (ADR 0050 and 0051 in the web repository): the words the screens
// show, after apps/web/lib/schools.ts and the web's school pages. Nothing here
// talks to the API, so the tests can read it.

/** What a member is told when a link leads to Find your set and it is not open to them. */
const val FIND_YOUR_SET_NOT_OPEN = "Find your set is not open to you yet."

/** The kinds of school, in the web's order, with their names. */
val SCHOOL_KINDS = listOf(
    "primary_school" to "Nursery and primary school",
    "secondary_school" to "Secondary school",
    "university" to "University",
    "polytechnic" to "Polytechnic",
    "college_of_education" to "College of education",
)

fun kindLabel(kind: String): String = SCHOOL_KINDS.firstOrNull { it.first == kind }?.second ?: "School"

/** One answer to "Who can find you here". */
data class FindableChoice(val value: String, val label: String, val hint: String)

/** The widest first, as on the website. Each hint says which circles the choice puts you in (ADR 0053). */
val FINDABLE_CHOICES = listOf(
    FindableChoice(
        FINDABLE_SCHOOL,
        "Anyone from this school",
        "Any member who adds this school, whatever their years. You join your set’s circle, if you have a set, and its circle for all years.",
    ),
    FindableChoice(
        FINDABLE_YEARS,
        "My years",
        "Only members who were here in any of your years, once they add the school too. You join your set’s circle, if you have a set.",
    ),
    FindableChoice(FINDABLE_ONLY_ME, "Only me", "Nobody can see that you were here, and you’re in none of its circles."),
)

/** What the forms start on for a school the member has not added yet (ADR 0055 in the web repository). */
const val DEFAULT_FINDABLE = FINDABLE_SCHOOL

/** The member's set or sets at a school, or null when they are in none: "2009 set", "2009 and 2010 sets". */
fun setsText(entry: SchoolEntry): String? = setsOf(entry).takeIf { it.isNotEmpty() }?.let { yourSetsText(it).removePrefix("your ") }

/** Who can find the member at a school, in a sentence on its page. */
fun findableText(findable: String): String = when (findable) {
    FINDABLE_SCHOOL -> "Anyone from this school can find you."
    FINDABLE_YEARS -> "Members from your years can find you."
    else -> "Only you can see that you were here."
}

/**
 * The welcome on a school's page just after adding it (ADR 0055): the member's set, and how
 * many are in its circle already. [others] leaves the member out; null when they are in no
 * circle there. [setCircle]: the circle is their set's, not the one for all years.
 */
fun welcomeText(entry: SchoolEntry, others: Int?, setCircle: Boolean): Pair<String, String> {
    if (entry.findable == FINDABLE_ONLY_ME) {
        return "Added to your schools" to "Only you can see that you were here. You can let people find you whenever you like."
    }
    val title = setsText(entry)?.let { "You’re in the $it" } ?: "Added to your schools"
    val where = if (setCircle) "your set’s circle" else "the circle for all years"
    return title to when {
        others == null -> "People from here show below as they add the school."
        others <= 0 -> "You’re the first one in $where. Others join it as they add the school."
        else -> "${if (others == 1) "1 person is" else "${grouped(others)} people are"} already in $where. Say hello."
    }
}

fun findableLabel(value: String): String = FINDABLE_CHOICES.firstOrNull { it.value == value }?.label ?: "Only me"

/** "Is it still open?", as the Add a school form asks it. */
val OPERATING_CHOICES = listOf(
    "open" to "Yes, it is still open",
    "closed" to "No, it has closed",
    "unknown" to "I am not sure",
)

/** The earliest year anyone may give. */
const val FIRST_SCHOOL_YEAR = 1900

/** How far ahead a university's last year may be, for members still there. */
const val YEARS_AHEAD = 7

const val SCHOOL_NAME_MAX = 120
const val SCHOOL_TOWN_MAX = 60
const val SCHOOL_LANDMARK_MAX = 80
const val OTHER_NAMES_MAX = 400

/** How many people each list shows on a school's page; the rest are on the list's own screen. */
const val FIRST_FEW = 5

/** This year in Nigeria, for the year fields' limits. */
fun lagosYear(): Int = Clock.System.now().toLocalDateTime(TimeZone.of("Africa/Lagos")).year

/** "1,234": a number as the web writes it in en-NG. */
fun grouped(n: Int): String {
    val digits = kotlin.math.abs(n).toString()
    val withCommas = digits.reversed().chunked(3).joinToString(",").reversed()
    return if (n < 0) "-$withCommas" else withCommas
}

/** "3 people", "A few people" or "No one yet". */
fun peopleText(people: People): String = when (people) {
    People.AFew -> "A few people"
    is People.Count -> if (people.number == 0) "No one yet" else "${grouped(people.number)} people"
}

/** Who is who (ADR 0051): the heading over its two fields on a school's page, and what it says under it. */
const val WHO_IS_WHO_TITLE = "How people there knew you"
const val WHO_IS_WHO_HINT = "Both are optional. Only people who can find you here see them, in this school’s lists."

/** The API takes at most 60 characters in each. */
const val WHO_IS_WHO_MAX = 60

/** "Class or house" at a primary or secondary school, "Course or department" anywhere else. */
fun classOrCourseLabel(kind: String): String =
    if (kind == "primary_school" || kind == "secondary_school") "Class or house" else "Course or department"

fun classOrCourseHint(kind: String): String = when (kind) {
    "primary_school" -> "For example, Primary 6A or Blue House."
    "secondary_school" -> "For example, SS3B or Blue House."
    else -> "For example, Mechanical Engineering."
}

/** What the years fields say. A primary or secondary school is added once you have finished there (ADR 0050 and 0056 in the web repository). */
fun yearsHint(kind: String): String {
    val set = "Your set is usually the year you finished: \"2009 set\"."
    return when (kind) {
        "primary_school" -> "$set Add a nursery or primary school once you have finished there."
        "secondary_school" -> "$set Add a secondary school once you have finished there."
        else -> "The year you finished, or the year you expect to finish."
    }
}

/** An example name for this kind of school, in the empty name field. */
fun nameExample(kind: String): String = when (kind) {
    "primary_school" -> "Seventh-day Adventist Primary School"
    "university" -> "Obafemi Awolowo University"
    "polytechnic" -> "Yaba College of Technology"
    "college_of_education" -> "Federal College of Education, Zaria"
    else -> "Seventh-day Adventist Secondary School"
}

/** "Ada Nwosu · SS3B": who someone was at a school, or null when they gave neither. */
fun whoIsWhoText(knownAs: String?, classOrCourse: String?): String? =
    listOfNotNull(knownAs?.trim()?.ifEmpty { null }, classOrCourse?.trim()?.ifEmpty { null }).joinToString(" · ").ifEmpty { null }

/** "2003–2009", with "(left early)" when they did. */
fun yearsText(startYear: Int, endYear: Int, leftEarly: Boolean): String {
    val years = if (startYear == endYear) "$startYear" else "$startYear–$endYear"
    return if (leftEarly) "$years (left early)" else years
}

fun yearsText(entry: SchoolEntry): String = yearsText(entry.startYear, entry.endYear, entry.leftEarly)

/** "From 1976", "Until 1975", "1976–2003", or null when the years are not known. */
fun spanText(from: Int?, to: Int?): String? = when {
    from != null && to != null -> if (from == to) "$from" else "$from–$to"
    from != null -> "From $from"
    to != null -> "Until $to"
    else -> null
}

/** "Closed in 2011", or "Closed" when the year is not known. */
fun closedText(year: Int?): String = if (year != null) "Closed in $year" else "Closed"

/** "Eleyi, Ife Central, Osun" in Nigeria; "Accra, Ghana" abroad. A town named like its LGA, or written with its state ("Yaba, Lagos"), says it once. */
fun placeText(place: SchoolPlace, countries: CountryNames): String {
    val parts = if (place.country == "NG") listOf(place.town, place.lgaName, place.stateName) else listOf(place.town, countries.of(place.country))
    return parts.filterNotNull().flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
}

/** What a school's line under its name says: its kind, place, and when it closed. */
fun aboutLine(kind: String, place: SchoolPlace?, operating: String, closedYear: Int?, countries: CountryNames): String =
    listOfNotNull(kindLabel(kind), place?.let { placeText(it, countries) }, if (operating == "closed") closedText(closedYear) else null)
        .filter { it.isNotBlank() }
        .joinToString(" · ")

/** How many have added a school, in the year searched for or ever. The count never includes you, so one of yours says "else". */
fun resultPeople(school: SchoolResult, year: Int?): String {
    val others = if (school.mine) " besides you" else ""
    val none = school.people.none
    return if (year != null) {
        if (none) "No one${if (school.mine) " else" else ""} from $year yet" else "${peopleText(school.people)} from $year$others"
    } else {
        if (none) "No one${if (school.mine) " else" else ""} has added it yet" else "${peopleText(school.people)}$others added it"
    }
}

/**
 * The lists a member gets at a school: no set if they are in none (they left early and
 * picked no set), the rest of the school only if they let all of it find them.
 */
fun peopleListsFor(leftEarly: Boolean, findable: String, setYear: Int? = null): List<PeopleList> = PeopleList.entries.filter {
    when (it) {
        PeopleList.Set -> setYear != null || !leftEarly
        PeopleList.School -> findable == FINDABLE_SCHOOL
        PeopleList.Years -> true
    }
}

/** A list's heading. [sets]: the member's sets ([setsNamed]), which the set list is named by. */
fun peopleListTitle(list: PeopleList, sets: List<Int>): String = when (list) {
    PeopleList.Set -> yourSetsText(sets, capital = true)
    PeopleList.Years -> "Around your years"
    PeopleList.School -> "Others from this school"
}

/** What a list says about itself under its heading; the set list says "either" for a member in two sets. */
fun peopleListHint(list: PeopleList, sets: List<Int> = emptyList()): String = when (list) {
    PeopleList.Set ->
        if (sets.size > 1) "People in either of your sets: they finished one of those years, or were in that class."
        else "People in the same set as you: they finished that year, or were in that class."
    PeopleList.Years -> "Your seniors and juniors: people who were here in some of your years."
    PeopleList.School -> "People from other years who also let anyone from this school find them."
}

/** What an empty list says. */
fun emptyPeopleText(list: PeopleList, sets: List<Int>): String = when (list) {
    PeopleList.Set -> "Nobody from ${yourSetsText(sets)} can be shown yet. People show here once they add this school and let their years find them."
    PeopleList.Years -> "Nobody around your years can be shown yet. People show here once they add this school and let their years find them."
    PeopleList.School -> "Nobody from other years can be shown yet."
}

/** The button under a list's first few: "See all 12 from your 2009 set". */
fun seeAllText(list: PeopleList, total: Int?, sets: List<Int>): String {
    val who = when (list) {
        PeopleList.Set -> "from ${yourSetsText(sets)}"
        PeopleList.Years -> "around your years"
        PeopleList.School -> "from other years"
    }
    return if (total != null) "See all ${grouped(total)} $who" else "See all $who"
}

/** How many a whole list has: "1 person" or "12 people". */
fun totalText(total: Int): String = if (total == 1) "1 person" else "${grouped(total)} people"

/** While a member chose Only me at a school: how many from their set and their years added it, and why they see no names. */
fun onlyMeText(set: People?, years: People, sets: List<Int>): String {
    val parts = listOfNotNull(
        set?.takeIf { !it.none }?.let { "${peopleText(it)} from ${yourSetsText(sets)}" },
        years.takeIf { !it.none }?.let { "${peopleText(it)} from around your years" },
    )
    val counts = if (parts.isEmpty()) "Nobody from your years has added this school yet." else parts.joinToString(" and ") + " added this school."
    return "$counts You chose Only me here, so you see who they are only once you let them see you too."
}

/** "You hid 2 people from your lists here." */
fun hiddenText(hidden: Int): String = "You hid ${if (hidden == 1) "1 person" else "${grouped(hidden)} people"} from your lists here."

/** The button after [hiddenText]. */
fun showAgainText(hidden: Int): String = if (hidden == 1) "Show them again" else "Show them all again"

/** The note after "I don't know this person". */
fun justHidText(handle: String): String = "@$handle is hidden from your lists at this school. Nobody is told."

/** How many members have added a school, under Members from this school. */
fun membersText(people: People, mine: Boolean): String = when {
    people.none -> if (mine) "No one else has added it yet." else "No one has added it yet."
    else -> "${peopleText(people)} ${if (mine) "besides you have" else "have"} added it."
}

/** "Opened in 1976 · Still open", or null when neither is known. */
fun aboutYearsText(openedYear: Int?, operating: String, closedYear: Int?): String? = listOfNotNull(
    openedYear?.let { "Opened in $it" },
    when (operating) {
        "open" -> "Still open"
        "closed" -> closedText(closedYear)
        else -> null
    },
).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** A place under About this school: "Eleyi, Ife Central, Osun · near the old market · From 1980". */
fun placeLine(place: SchoolPlace, countries: CountryNames): String =
    listOfNotNull(placeText(place, countries), place.landmark?.takeIf { it.isNotBlank() }?.let { "near $it" }, spanText(place.fromYear, place.toYear))
        .joinToString(" · ")

/** Under a follow from someone at a school you share: "From your 2009 set at …". */
fun schoolTieText(school: NotificationSchool): String = when (school.tie) {
    "set" -> if (school.year != null) "From your ${school.year} set at ${school.name}" else "From around your years at ${school.name}"
    "years" -> "From around your years at ${school.name}"
    else -> "From ${school.name}"
}

/** Every country but Nigeria, by name, as the place pickers list them. */
fun countryChoices(codes: List<String>, names: CountryNames): List<Pair<String, String>> =
    codes.filter { it != "NG" }.map { it to names.of(it) }.sortedWith(compareBy({ sortKey(it.second) }, { it.second }))

/**
 * A name as English orders it: "Åland Islands" with the As and "Côte d’Ivoire"
 * with the Cs, as the web's `localeCompare(…, 'en')` puts them.
 */
fun sortKey(name: String): String = buildString(name.length) {
    for (c in name.lowercase()) append(
        when (c) {
            'à', 'á', 'â', 'ã', 'ä', 'å', 'ā' -> 'a'
            'ç' -> 'c'
            'è', 'é', 'ê', 'ë' -> 'e'
            'ì', 'í', 'î', 'ï' -> 'i'
            'ñ' -> 'n'
            'ò', 'ó', 'ô', 'õ', 'ö', 'ø' -> 'o'
            'ù', 'ú', 'û', 'ü' -> 'u'
            'ý', 'ÿ' -> 'y'
            else -> c
        },
    )
}

private val YEAR = Regex("^\\d{4}$")

/** A year typed in a field, or null when it is empty or not four digits. */
fun yearOf(text: String): Int? = text.trim().takeIf { YEAR.matches(it) }?.toInt()

/** What a year field keeps of what is typed: digits only, four at most. */
fun yearInput(text: String): String = text.filter { it in '0'..'9' }.take(4)

/** The words when a member has not given both years. */
const val YEARS_NEEDED = "Give the year you started and the year you finished, like 2003 and 2009."

/** The years form's set field (ADR 0051, picking your set), in the website's words. */
const val SET_YEAR_LABEL = "Your set, if it isn’t the year you finished"
const val SET_YEAR_HINT = "If you left early or repeated a class, give the year your class finished. Leave it empty otherwise."
const val SET_YEAR_NEEDED = "Give your set as a year, like 2009, or leave it empty."

/** The years form's second set (ADR 0051), for someone who repeated a class or spent an extra year. */
const val OTHER_SET_YEAR_LABEL = "Your other set"
const val OTHER_SET_YEAR_HINT =
    "If you repeated a class or spent an extra year, you can be in two sets here. Give the year the other set finished. Your two sets can be at most 2 years apart."
const val OTHER_SET_YEAR_NEEDED = "Give your other set as a year, like 2010, or leave it empty."

/** The set a member is in at a school, by the year it finished, or null when they are in none (the API's rule). */
fun setYearOf(entry: SchoolEntry): Int? = entry.setYear ?: if (entry.leftEarly) null else entry.endYear

/** Every set a member is in at a school, oldest first: their set ([setYearOf]) and their other set, if any. Empty when they are in none. */
fun setsOf(entry: SchoolEntry): List<Int> = listOfNotNull(setYearOf(entry), entry.otherSetYear).distinct().sorted()

/**
 * The sets a screen names for a member ("your 2009 set"): [setsOf], or the year they
 * finished when they are in none, where no set list or count is shown anyway.
 */
fun setsNamed(entry: SchoolEntry): List<Int> = setsOf(entry).ifEmpty { listOf(entry.endYear) }

/** "your 2009 set", or "your 2009 and 2010 sets" for a member in two; [capital] starts it with "Your". */
fun yourSetsText(sets: List<Int>, capital: Boolean = false): String {
    val your = if (capital) "Your" else "your"
    return when (sets.size) {
        0 -> "$your set"
        1 -> "$your ${sets[0]} set"
        else -> "$your ${sets.dropLast(1).joinToString(", ")} and ${sets.last()} sets"
    }
}

/**
 * Whether the API said Find your set is not open to this member: 404 without a code
 * (the flag is off, so the route is not there) or 403 `adults_only`.
 */
fun schoolsClosed(e: Throwable): Boolean =
    e is ApiException && ((e.status == 404 && e.code == null) || (e.status == 403 && e.code == "adults_only"))

/** A 404 for a school that is not there. */
fun schoolMissing(e: Throwable): Boolean = e is ApiException && e.status == 404 && e.code == "not_found"

/**
 * The API's words for a refusal, or [fallback] when it gave none a member can act on
 * (an input check's report starts with ✖), as the web's `refusalOf`.
 */
fun refusalWords(e: Throwable, fallback: String): String {
    val api = e as? ApiException ?: return fallback
    val given = api.details?.get("message") as? JsonPrimitive
    val words = api.message
    return if (api.status in 400..499 && given != null && words != null && words.isNotBlank() && !words.startsWith("✖")) words else fallback
}

/** What a screen says when Find your set is not open to the member: the API's words, when it gave a reason. */
fun closedWords(e: Throwable): String = (e as? ApiException)?.takeIf { it.code == "adults_only" }?.message ?: FIND_YOUR_SET_NOT_OPEN

/** A note a screen shows once, after something done on another screen: its words, and the change it is about, if any. */
data class SchoolNote(val text: String, val changeId: String? = null)

/** Where a note is left: Find your set, a school's page, or its History. */
object NoteAt {
    const val FIND_YOUR_SET = "find-your-set"
    fun school(slug: String) = "school:$slug"
    fun history(slug: String) = "history:$slug"
}

/**
 * What changes the member's schools elsewhere in the app, for the screens that show
 * them (Find your set, Settings, a school's page and its History): a school added,
 * changed, removed or corrected. A note is left for the screen named by `at`, which
 * says it once it is shown again ("Removed from your schools.").
 */
class SchoolChanges {
    private val _changed = MutableSharedFlow<Any>(extraBufferCapacity = 8)

    /** Each change, as who made it: the view model that passed itself as `from`, or Unit. */
    val changed: SharedFlow<Any> = _changed.asSharedFlow()

    private val notes = mutableMapOf<String, SchoolNote>()

    /** Something changed. [from]: the screen that changed it, which has already redrawn itself. */
    fun changed(note: String? = null, at: String = NoteAt.FIND_YOUR_SET, changeId: String? = null, from: Any? = null) {
        if (note != null) notes[at] = SchoolNote(note, changeId)
        _changed.tryEmit(from ?: Unit)
    }

    /** The note left for the screen at [at], once. */
    fun takeNote(at: String = NoteAt.FIND_YOUR_SET): SchoolNote? = notes.remove(at)

    private var toSearch = false

    /** Find your set opens next at its search, under the member's schools: Add another school, on Your circles. */
    fun openAtSearch() {
        toSearch = true
    }

    /** Whether to open at the search, once. */
    fun takeToSearch(): Boolean = toSearch.also { toSearch = false }
}

/** The most schools a search brings back (the API's limit). */
const val SEARCH_LIMIT = 20
const val FOUND_MORE = "There may be more. Add part of the name, or a town, to narrow it down."

/** The heading over a search's schools: a full list is the first of them, not all of them. */
fun foundText(count: Int): String = when {
    count == 1 -> "1 school found"
    count >= SEARCH_LIMIT -> "The first $count schools"
    else -> "$count schools found"
}

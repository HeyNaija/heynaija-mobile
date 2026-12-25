package ng.heynaija.app.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

// Find your set (ADR 0050 and 0051 in the web repository): the JSON of
// apps/api/src/schools, after `apps/web/lib/schools.ts`. Every field has a
// default, so an answer from an older server still decodes.

/**
 * How many people, as the API lets a page show it: 0, the number from 3 up, or
 * "a few" for 1 or 2 ([AFew]), never the number.
 */
@Serializable(with = PeopleSerializer::class)
sealed class People {
    data class Count(val number: Int) : People()
    data object AFew : People()

    /** Nobody: 0. */
    val none: Boolean get() = this == Count(0)

    companion object {
        val None: People = Count(0)
    }
}

/** `3`, `0` or `"a_few"`; anything else reads as nobody. */
object PeopleSerializer : KSerializer<People> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("ng.heynaija.app.api.People", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): People {
        val primitive = (decoder as? JsonDecoder)?.decodeJsonElement() as? JsonPrimitive ?: return People.None
        if (primitive.isString) return if (primitive.content == "a_few") People.AFew else People.None
        return primitive.intOrNull?.let { People.Count(it) } ?: People.None
    }

    override fun serialize(encoder: Encoder, value: People) = when (value) {
        People.AFew -> encoder.encodeString("a_few")
        is People.Count -> encoder.encodeInt(value.number)
    }
}

/** Where a school is, or was in some years: a Nigerian state, LGA and town, or a town abroad. */
@Serializable
data class SchoolPlace(
    val id: String = "",
    /** ISO 3166 code; NG is Nigeria, where [state] and [lga] are slugs. */
    val country: String = "NG",
    val state: String? = null,
    val lga: String? = null,
    val town: String = "",
    val landmark: String? = null,
    val stateName: String? = null,
    val lgaName: String? = null,
    val fromYear: Int? = null,
    val toYear: Int? = null,
)

/** A school found by search, or offered by "Is it one of these?": its name and place as they were in the year asked about. */
@Serializable
data class SchoolResult(
    val slug: String,
    /** 'primary_school', 'secondary_school', 'university', 'polytechnic' or 'college_of_education'. */
    val kind: String = "secondary_school",
    val name: String = "",
    val place: SchoolPlace? = null,
    /** 'open', 'closed' or 'unknown'. */
    val operating: String = "unknown",
    val closedYear: Int? = null,
    /** How many have added it (in the year searched for), never counting the viewer. */
    val people: People = People.None,
    /** One of the viewer's own schools. */
    val mine: Boolean = false,
)

@Serializable
internal data class AddedSchool(val slug: String)

@Serializable
internal data class SchoolResults(val schools: List<SchoolResult> = emptyList())

/** A member's years at a school, and their choices there. */
@Serializable
data class SchoolEntry(
    val startYear: Int = 0,
    val endYear: Int = 0,
    val leftEarly: Boolean = false,
    /** Which of the school's places they went to; null when not given. */
    val siteId: String? = null,
    /** Who can find them here: 'only_me', 'years' or 'org'. */
    val findable: String = FINDABLE_ONLY_ME,
    val onProfile: Boolean = false,
    /** On a school's page only: how many people they hid from their lists there (ADR 0051). */
    val hidden: Int = 0,
    /** On a school's page only: the school a merge moved them from (ADR 0052), which "This isn't my school" goes back to. */
    val mergedFrom: SchoolRef? = null,
    /**
     * Who is who (ADR 0051): the name they went by there, and their class or house, or
     * course. Null when not given. Sent only when not null: null leaves it as it is, and
     * "" empties it.
     */
    val knownAs: String? = null,
    val classOrCourse: String? = null,
    /**
     * The set they picked (ADR 0051, picking your set), by the year it finished: the
     * class they were in when they left early, or their set after repeating a class.
     * Null: the year they finished, or no set if they left early ([setYearOf]).
     */
    val setYear: Int? = null,
    /**
     * A second set there, by the year it finished, for someone who repeated a class or
     * spent an extra year (ADR 0051): never their set, and only while they have one.
     * Null: no second set ([setsOf]).
     */
    val otherSetYear: Int? = null,
    /** Send [setYear] and [otherSetYear] (null clears each): only from the years form. Left out, the API keeps them as they are. */
    @Transient val sendSets: Boolean = false,
)

/** One of the member's schools: their years, and how many from their set and their years have added it too. */
@Serializable
data class MySchool(
    val slug: String,
    val kind: String = "secondary_school",
    val name: String = "",
    val place: SchoolPlace? = null,
    val operating: String = "unknown",
    val closedYear: Int? = null,
    val entry: SchoolEntry = SchoolEntry(),
    val addedAt: String = "",
    /** People in the member's sets, both when they are in two (ADR 0051); null when they are in none. */
    val set: People? = null,
    /** People whose years overlap theirs. */
    val years: People = People.None,
)

@Serializable
internal data class MySchools(val schools: List<MySchool> = emptyList())

/** One of a school's names, and the years it had it. */
@Serializable
data class SchoolName(val id: String = "", val name: String = "", val fromYear: Int? = null, val toYear: Int? = null)

/**
 * A short form of a school's name ("SDA"). The API answers `{ id, name }`; a server
 * from steps 1 and 2 answered the name alone, which reads with no [id].
 */
@Serializable(with = ShortFormSerializer::class)
data class SchoolShortForm(val id: String = "", val name: String = "")

object ShortFormSerializer : KSerializer<SchoolShortForm> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("ng.heynaija.app.api.SchoolShortForm", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): SchoolShortForm =
        when (val element = (decoder as? JsonDecoder)?.decodeJsonElement()) {
            is JsonPrimitive -> SchoolShortForm(name = element.contentOrNull ?: "")
            is JsonObject -> SchoolShortForm(
                id = (element["id"] as? JsonPrimitive)?.contentOrNull ?: "",
                name = (element["name"] as? JsonPrimitive)?.contentOrNull ?: "",
            )
            else -> SchoolShortForm()
        }

    override fun serialize(encoder: Encoder, value: SchoolShortForm) = encoder.encodeString(value.name)
}

/** A set big enough to show: 3 or more people in the set that finished in [year]. */
@Serializable
data class SchoolSet(val year: Int, val people: Int = 0)

/** A school's page: its names and places over the years, how many have added it, and the member's own years there. */
@Serializable
data class SchoolPage(
    val slug: String,
    val kind: String = "secondary_school",
    /** Its name in the member's years (or now). */
    val name: String = "",
    val place: SchoolPlace? = null,
    val operating: String = "unknown",
    val closedYear: Int? = null,
    val openedYear: Int? = null,
    val names: List<SchoolName> = emptyList(),
    val shortForms: List<SchoolShortForm> = emptyList(),
    val places: List<SchoolPlace> = emptyList(),
    /** Everyone who has added it, other than the member. */
    val people: People = People.None,
    /** Newest first. */
    val sets: List<SchoolSet> = emptyList(),
    /** The member's years and choices here; null when it is not one of theirs. */
    val mine: SchoolEntry? = null,
    /** Merged into another school (ADR 0052): that school's slug, which opens instead. */
    val mergedInto: String? = null,
    /** Site moderators locked its details (ADR 0052): no changes or merges. */
    val locked: Boolean = false,
    /** Changes and merges waiting for answers here. */
    val waiting: Int = 0,
    /** The viewer is a site moderator, who can lock it and undo changes at once. */
    val moderator: Boolean = false,
)

/** The lists of people at one of the member's schools (ADR 0051), as the API names them. */
enum class PeopleList(val key: String) {
    /** People in the member's set, or in either of them when they are in two. */
    Set("set"),
    /** People whose years overlap, outside the set: seniors and juniors. */
    Years("years"),
    /** People from other years; only while both let anyone from the school find them. */
    School("school");

    companion object {
        fun of(key: String): PeopleList? = entries.firstOrNull { it.key == key }
    }
}

/** One person in a list at a school: as in a list on a profile, with their years there. */
@Serializable
data class SchoolPerson(
    val handle: String,
    val displayName: String? = null,
    /** Avatar path without the size suffix; see [mediaUrl]. */
    val avatar: String? = null,
    val founder: Boolean = false,
    val bio: String = "",
    val identityBadge: Boolean = false,
    val automatedBadge: Boolean = false,
    val followsYou: Boolean = false,
    val viewerFollows: Boolean = false,
    val isSelf: Boolean = false,
    val startYear: Int = 0,
    val endYear: Int = 0,
    val leftEarly: Boolean = false,
    /** Who is who (ADR 0051): the name they went by there, and their class or course, when they gave them. */
    val knownAs: String? = null,
    val classOrCourse: String? = null,
)

/** A page of a list, newest added first. [total] comes with the first page only. */
@Serializable
data class SchoolPeoplePage(val members: List<SchoolPerson> = emptyList(), val cursor: String? = null, val total: Int? = null)

/** Nigeria's states and their LGAs, and the codes of every country a school abroad can be in. */
@Serializable
data class SchoolPlaces(val states: List<PlaceState> = emptyList(), val countries: List<String> = emptyList())

@Serializable
data class PlaceState(val slug: String, val name: String, val lgas: List<PlaceArea> = emptyList())

@Serializable
data class PlaceArea(val slug: String, val name: String)

/** A search: a country (Nigeria by default), then a state, LGA and town, a year and a name, each optional. */
data class SchoolSearch(
    val country: String = "NG",
    val state: String? = null,
    val lga: String? = null,
    val town: String? = null,
    val year: Int? = null,
    val q: String? = null,
)

/** A new school, as `POST /v1/schools` takes it. */
data class NewSchool(
    val kind: String,
    val name: String,
    val otherNames: List<String>,
    val country: String,
    val state: String?,
    val lga: String?,
    val town: String,
    val landmark: String?,
    val operating: String,
    val closedYear: Int?,
    val entry: SchoolEntry,
    /** The member has seen the schools it may be, and said theirs is different. */
    val confirmNew: Boolean = false,
)

/** What adding a school answers: its slug, or the schools it may already be ("Is it one of these?"). */
sealed interface AddSchoolAnswer {
    data class Added(val slug: String) : AddSchoolAnswer
    data class Matches(val matches: List<SchoolResult>) : AddSchoolAnswer
}

/** A follow notification's school (ADR 0051): the closest tie between the follower and the member there. */
@Serializable
data class NotificationSchool(
    val slug: String = "",
    val name: String = "",
    /** 'set', 'years' or 'school'. */
    val tie: String = "school",
    /** The set's year, for a 'set' tie. */
    val year: Int? = null,
)

// Step 3 (ADR 0052): members correct the list of schools. A change waits for answers
// from the school's other members, goes live, lapses or is withdrawn; anything live
// can be undone. Nobody is named, except to site moderators.

/** A school as a change names it. */
@Serializable
data class SchoolRef(val slug: String = "", val name: String = "")

/**
 * What a change says a name, a place, the details or a merge was or becomes. The API
 * sends one of four shapes, by the change's `what`; their fields never clash, so one
 * class holds them all: a name (`name`, `shortForm`, years), a place (country to
 * landmark, years, and its state's and LGA's names), the details (`kind`,
 * `openedYear`, `operating`, `closedYear`), or a merge's two names (`from`, `into`).
 */
@Serializable
data class ChangeValue(
    val name: String? = null,
    val shortForm: Boolean = false,
    val fromYear: Int? = null,
    val toYear: Int? = null,
    val country: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val town: String? = null,
    val landmark: String? = null,
    val stateName: String? = null,
    val lgaName: String? = null,
    val kind: String? = null,
    val openedYear: Int? = null,
    val operating: String? = null,
    val closedYear: Int? = null,
    val from: String? = null,
    val into: String? = null,
) {
    /** A place's value as a place, for the words places are shown in. */
    fun asPlace(): SchoolPlace = SchoolPlace(
        country = country ?: "NG",
        state = state,
        lga = lga,
        town = town.orEmpty(),
        landmark = landmark,
        stateName = stateName,
        lgaName = lgaName,
        fromYear = fromYear,
        toYear = toYear,
    )
}

/** One side of a merge: how many of its members said yes and no, and how many yeses it needs. */
@Serializable
data class MergeSide(val slug: String = "", val name: String = "", val yes: Int = 0, val no: Int = 0, val needed: Int = 0)

/** A merge (or its undo): the school that goes, the one that stays, and each side's answers. */
@Serializable
data class ChangeMerge(val from: SchoolRef = SchoolRef(), val into: SchoolRef = SchoolRef(), val sides: List<MergeSide> = emptyList())

/** A change as a school's History and the questions show it. No [before] adds; no [after] removes. */
@Serializable
data class SchoolChange(
    val id: String,
    /** The school whose history it is in: for a merge, the one that goes. */
    val school: SchoolRef = SchoolRef(),
    /** 'name', 'site', 'details' or 'merge'. */
    val what: String = "name",
    val before: ChangeValue? = null,
    val after: ChangeValue? = null,
    val merge: ChangeMerge? = null,
    /** An undo: the change it undoes. */
    val undoes: String? = null,
    /** 'waiting', 'live', 'lapsed', 'withdrawn' or 'undone'. */
    val status: String = "waiting",
    /** 'expired', 'outdated', 'locked', 'merged' or 'refused'. */
    val lapseReason: String? = null,
    val createdAt: String = "",
    val decidedAt: String? = null,
    /** A site moderator's Undo now. */
    val byModerator: Boolean = false,
    /** The viewer suggested it. */
    val yours: Boolean = false,
    /** Who suggested it, for site moderators only; null to everyone else. */
    val proposedBy: String? = null,
    /** The member who suggested it counts as a yes. */
    val yes: Int = 0,
    val no: Int = 0,
    /** While it waits with no "no": when it goes live. */
    val livesAt: String? = null,
    /** While it waits: when it lapses. */
    val lapsesAt: String? = null,
    val yourAnswer: Boolean? = null,
    val canAnswer: Boolean = false,
    val canWithdraw: Boolean = false,
    val canUndo: Boolean = false,
    val canUndoNow: Boolean = false,
)

@Serializable
data class HistorySchool(val slug: String = "", val name: String = "", val locked: Boolean = false)

/** A page of a school's history, newest first. */
@Serializable
data class SchoolHistory(
    val school: HistorySchool = HistorySchool(),
    val changes: List<SchoolChange> = emptyList(),
    val cursor: String? = null,
    /** The viewer has this school on their list, so they can suggest changes and answer. */
    val member: Boolean = false,
    val moderator: Boolean = false,
)

@Serializable
internal data class ChangeAnswer(val change: SchoolChange)

@Serializable
internal data class ChangeList(val changes: List<SchoolChange> = emptyList())

/** One change a member suggests on Suggest a change: to a name, a place, or the details. */
sealed interface ChangeInput {
    /** Adds a name ([targetId] null), changes one, or removes one ([after] null). */
    data class Name(val targetId: String?, val after: NameInput?) : ChangeInput
    /** Adds a place, changes one, or removes one, the same way. */
    data class Site(val targetId: String?, val after: SiteInput?) : ChangeInput
    data class Details(val kind: String, val openedYear: Int?, val operating: String, val closedYear: Int?) : ChangeInput
}

data class NameInput(val name: String, val shortForm: Boolean, val fromYear: Int?, val toYear: Int?)

data class SiteInput(
    val country: String,
    val state: String?,
    val lga: String?,
    val town: String,
    val landmark: String?,
    val fromYear: Int?,
    val toYear: Int?,
)

/** What a school can be reported for, in the web's words and order. */
val SCHOOL_REPORT_REASONS = listOf(
    "hate" to "Hateful or offensive words",
    "spam" to "Spam, or not a real school",
    "other" to "Something else",
)

const val FINDABLE_ONLY_ME = "only_me"
const val FINDABLE_YEARS = "years"
const val FINDABLE_SCHOOL = "org"

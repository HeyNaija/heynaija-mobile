package ng.heynaija.app.schools

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.ChangeValue
import ng.heynaija.app.api.MergeSide
import ng.heynaija.app.api.SchoolChange
import ng.heynaija.app.api.SchoolPlace
import ng.heynaija.app.platform.CountryNames
import ng.heynaija.app.platform.of
import ng.heynaija.app.ui.timeAgo

// Find your set, step 3 (ADR 0052 in the web repository): the words for a school's
// changes, after apps/web/lib/schools.ts. Nobody is named, except to site moderators.

/** A name as a change shows it: "SDA Eleyi · 1976–2003", or "SDA (short form)". */
fun nameValueText(value: ChangeValue): String =
    if (value.shortForm) "${value.name.orEmpty()} (short form)"
    else listOfNotNull(value.name, spanText(value.fromYear, value.toYear)).joinToString(" · ")

/** A place as a change shows it: "Eleyi, Ife Central, Osun · near the old market · From 1980". */
fun siteValueText(value: ChangeValue, countries: CountryNames): String = placeLine(value.asPlace(), countries)

/** "Still open", "Closed in 2011", "Closed" or "Not sure". */
fun operatingText(operating: String?, closedYear: Int?): String = when (operating) {
    "open" -> "Still open"
    "closed" -> closedText(closedYear)
    else -> "Not sure"
}

/** Every name a change shows is a short form (a short form changed into a full name, or back, is a name). */
private fun allShortForms(vararg values: ChangeValue?): Boolean {
    val given = values.filterNotNull()
    return given.isNotEmpty() && given.all { it.shortForm }
}

/** One line of what a change does: what it was and what it is. One of them is null when it adds or removes. */
data class ChangeLine(val label: String, val before: String?, val after: String?)

/** What a change does, line by line; a details change lists only what differs. A merge has none: its schools say it. */
fun changeRows(change: SchoolChange, countries: CountryNames): List<ChangeLine> {
    val before = change.before
    val after = change.after
    return when (change.what) {
        "name" -> listOf(
            ChangeLine(if (allShortForms(before, after)) "Short form" else "Name", before?.let(::nameValueText), after?.let(::nameValueText)),
        )
        "site" -> listOf(ChangeLine("Place", before?.let { siteValueText(it, countries) }, after?.let { siteValueText(it, countries) }))
        "details" -> {
            if (after == null) return emptyList()
            val rows = mutableListOf<ChangeLine>()
            fun line(label: String, was: String?, now: String) {
                if (was != now) rows += ChangeLine(label, was, now)
            }
            fun opened(value: ChangeValue) = value.openedYear?.toString() ?: "Not given"
            line("Kind", before?.let { kindLabel(it.kind.orEmpty()) }, kindLabel(after.kind.orEmpty()))
            line("Year opened", before?.let(::opened), opened(after))
            line("Open or closed", before?.let { operatingText(it.operating, it.closedYear) }, operatingText(after.operating, after.closedYear))
            rows
        }
        else -> emptyList()
    }
}

/** What a change is, as a noun with its article: "a new name", "a place change", "a merge". */
private fun changeNoun(what: String, before: ChangeValue?, after: ChangeValue?): String = when (what) {
    "name" -> {
        val noun = if (allShortForms(before, after)) "short form" else "name"
        when {
            before == null -> "a new $noun"
            after == null -> "a $noun removal"
            else -> "a $noun change"
        }
    }
    "site" -> when {
        before == null -> "a new place"
        after == null -> "a place removal"
        else -> "a place change"
    }
    "details" -> "a details change"
    "merge" -> "a merge"
    else -> "a change"
}

/**
 * A change's heading: "New name", "Place change", "Same school as another"; an undo
 * names what it undoes: "Undo of a new name", "Undo of a merge".
 */
fun changeTitle(change: SchoolChange): String {
    // The undo puts back what the change replaced: read the change the other way round.
    if (change.undoes != null) return "Undo of ${changeNoun(change.what, change.after, change.before)}"
    if (change.what == "merge") return if (change.after != null) "Same school as another" else "Undo of a merge"
    return changeNoun(change.what, change.before, change.after).removePrefix("an ").removePrefix("a ").replaceFirstChar { it.uppercase() }
}

/** A merge in one sentence: which school joins which, or, undone, which becomes its own again. */
fun mergeText(change: SchoolChange): String? {
    val merge = change.merge ?: return null
    val from = merge.from.name
    val into = merge.into.name
    return if (change.after != null) "“$from” and “$into” are the same school. “$from” becomes part of “$into”."
    else "“$from” becomes a school of its own again, apart from “$into”. Members who came from it move back."
}

/** A side of a merge's answers: "Yes 1 (2 needed) · No 0". */
fun mergeSideText(side: MergeSide): String = "Yes ${side.yes}${if (side.needed > 0) " (${side.needed} needed)" else ""} · No ${side.no}"

/** A change's answers: "Yes 2 · No 1". The member who suggested it counts as a yes. */
fun answersText(change: SchoolChange): String = "Yes ${change.yes} · No ${change.no}"

/** The status, short, for a label: "Waiting for answers", "Live", "Lapsed", "Withdrawn", "Undone". */
fun changeStatusLabel(status: String): String = when (status) {
    "waiting" -> "Waiting for answers"
    "live" -> "Live"
    "lapsed" -> "Lapsed"
    "withdrawn" -> "Withdrawn"
    "undone" -> "Undone"
    else -> status.replaceFirstChar { it.uppercase() }
}

/** Why a change lapsed, in one sentence. */
fun lapseText(reason: String?): String = when (reason) {
    "expired" -> "It did not get enough answers in 14 days."
    "refused" -> "More members said No than Yes."
    "outdated" -> "What it changes was changed first."
    "locked" -> "Site moderators locked the school’s details."
    "merged" -> "The school became part of another school."
    else -> "It was not made."
}

/** What happened to a change that no longer waits, in one sentence; null while it waits or when it is live. */
fun outcomeText(change: SchoolChange): String? = when (change.status) {
    "lapsed" -> lapseText(change.lapseReason)
    "withdrawn" -> if (change.yours) "You withdrew it." else "The member who suggested it withdrew it."
    "undone" -> "A later change undid it."
    else -> null
}

private val MONTHS = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

/** A day in Nigeria: "22 December". A waiting change is decided within 14 days, so its days need no year. */
fun dayText(iso: String): String {
    val at = runCatching { Instant.parse(iso) }.getOrNull() ?: return iso
    val day = at.toLocalDateTime(TimeZone.of("Africa/Lagos")).date
    return "${day.day} ${MONTHS[day.month.ordinal]}"
}

/** While a change waits: when it goes live, what would make it sooner, and when it lapses. One sentence each. */
fun waitingText(change: SchoolChange): List<String> {
    if (change.status != "waiting") return emptyList()
    val merge = change.what == "merge" && change.after != null
    val lines = mutableListOf<String>()
    val livesAt = change.livesAt
    if (livesAt != null) {
        lines += "It goes live on ${dayText(livesAt)} if nobody${if (merge) " at either school" else ""} says No."
        lines += if (merge) "It goes live sooner once each school has enough Yes answers." else "It goes live sooner if another member says Yes."
    } else {
        lines += if (merge) "Someone said No, so each school needs more Yes than No answers." else "Someone said No, so it needs more Yes than No answers."
    }
    change.lapsesAt?.let { lines += "It lapses on ${dayText(it)} if it is not decided by then." }
    return lines
}

/** Your part in a change, in one sentence: you suggested it, or your answer. */
fun yourPartText(change: SchoolChange): String? {
    if (change.yours) return "You suggested it."
    val answer = change.yourAnswer ?: return null
    val said = if (answer) "You said Yes." else "You said No."
    return if (change.status == "waiting") "$said You can change your answer while it waits." else said
}

/** When it was suggested, and decided; to site moderators, by whom: "Suggested 3h by @ada · Decided 1h". */
fun suggestedText(change: SchoolChange, now: Instant, moderator: Boolean): String {
    fun ago(iso: String) = runCatching { timeAgo(Instant.parse(iso), now) }.getOrDefault("")
    val by = when {
        !moderator -> ""
        change.proposedBy != null -> " by @${change.proposedBy}"
        else -> " by an account that was deleted"
    }
    val decided = change.decidedAt?.takeIf { change.status != "waiting" }?.let {
        " · ${if (change.status == "withdrawn") "Withdrawn" else "Decided"} ${ago(it)}"
    }.orEmpty()
    return "Suggested ${ago(change.createdAt)}$by$decided"
}

/** Said under a change a site moderator made with Undo now. */
const val BY_MODERATOR_TEXT = "A site moderator made it at once with Undo now, with no answers."

/** What an action on a school's changes was, for the note after it. */
enum class ChangeDone { Suggest, Merge, Answer, Withdraw, Undo, UndoNow, Lock, Unlock }

/** What the screen says after an action on a school's changes, given the change's status after it. */
fun doneText(done: ChangeDone, status: String?): String = when (done) {
    ChangeDone.Suggest -> when (status) {
        "live" -> "Your change is live."
        "lapsed" -> "Your change could not be made. It says why below."
        else -> "Your change waits for other members’ answers."
    }
    ChangeDone.Merge -> when (status) {
        "live" -> "Your merge is live. The two schools are one now."
        "lapsed" -> "Your merge could not be made. It says why below."
        else -> "Your merge waits for answers from the members of both schools."
    }
    ChangeDone.Answer -> when (status) {
        "live" -> "Your answer is saved. The change is live now."
        "lapsed" -> "Your answer is saved. The change lapsed."
        else -> "Your answer is saved."
    }
    ChangeDone.Withdraw -> "You withdrew your change."
    ChangeDone.Undo -> when (status) {
        "live" -> "Your undo is live."
        "lapsed" -> "Your undo could not be made. It says why below."
        else -> "Your undo waits for other members’ answers."
    }
    ChangeDone.UndoNow -> "Undone at once. It is written to the moderation log."
    ChangeDone.Lock -> "The school’s details are locked. Changes that were waiting lapsed."
    ChangeDone.Unlock -> "The school’s details are unlocked."
}

/** How changes go live, as History lists it. */
val HOW_CHANGES_GO_LIVE = listOf(
    "A change goes live at once when nobody else at the school could answer it.",
    "Otherwise it goes live when another member says Yes and there are more Yes than No answers, or after 3 days if nobody says No.",
    "A merge needs 2 Yes answers from each school, or all of a school’s members if it has fewer. It also goes live after 7 days if nobody at either school says No.",
    "Anything still waiting after 14 days lapses.",
    "The member who suggested a change counts as a Yes.",
)

/** Suggesting a change, a merge or an undo counts toward 10 a day. */
const val SUGGESTED_TOO_MANY = "You can suggest up to 10 changes a day. Try again tomorrow."

/** Answering and the rest count toward the everyday limit. */
const val TOO_FAST = "You have done a lot in a short time. Wait a minute and try again."

/**
 * Words for a refused request about a school's changes, as the web's
 * `changeRefusal`: the rate limiter's own words are generic, so a 429 from it says
 * [tooMany]; any other refusal is the API's words, or [fallback].
 */
fun changeRefusal(e: Throwable, fallback: String, tooMany: String = TOO_FAST): String = when {
    e !is ApiException -> "Could not send it. Check your connection and try again."
    e.status == 429 -> if (e.code == "rate_limited") tooMany else refusalWords(e, tooMany)
    e.status >= 500 -> "Could not send it. Try again in a moment."
    else -> refusalWords(e, fallback)
}

/** Where Same school as another? searches: the school's state in Nigeria, or its country abroad. */
fun searchArea(place: SchoolPlace?, countries: CountryNames): String = when {
    place == null -> "schools in Nigeria"
    place.country != "NG" -> "schools in ${countries.of(place.country)}"
    place.stateName == null -> "schools in Nigeria"
    place.state == "fct" -> "schools in the Federal Capital Territory"
    else -> "schools in ${place.stateName} State"
}

/** On a school's page while site moderators have locked its details. */
const val LOCKED_TEXT = "Site moderators locked this school’s details, so nobody can change them for now. Members can still add it to their schools."

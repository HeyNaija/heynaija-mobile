package ng.heynaija.app.gists

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import ng.heynaija.app.api.GistView
import ng.heynaija.app.api.NotificationGist
import ng.heynaija.app.api.UpcomingGist
import ng.heynaija.app.ui.clock

// Scheduled Gists: the rules and the words, with no Compose, so commonTest covers them.
// Scheduling one, and moving its time, are done on the website; the apps show it,
// remind, and let its host start or cancel it.

/** How long before its time the host may start a scheduled Gist: the API refuses earlier with `too_early`. */
val START_EARLY = 15.minutes

/** How often a scheduled Gist's screen asks for it again, to see it start, move or end. */
const val SCHEDULED_POLL_MS = 30_000L

/**
 * Where a member who is not in the room stands with a Gist of [status]. Only a
 * live one can be joined: a scheduled one is not live, whatever else it says.
 */
fun phaseFor(status: String): Phase = when (status) {
    "scheduled" -> Phase.Scheduled
    "ended" -> Phase.Ended
    else -> Phase.Prejoin
}

/** The host of [view]: the role the API gives, or the member [meId] is. */
fun isHostOf(view: GistView, meId: String?) = view.viewer.role == "host" || (meId != null && view.host.id == meId)

/** A Gist that ended without ever starting: its host cancelled it, or never started it. */
fun didNotTakePlace(view: GistView) = view.status == "ended" && view.startedAt == null

fun endedHeading(view: GistView) = if (didNotTakePlace(view)) "This Gist did not take place" else "This Gist has ended"

const val DID_NOT_TAKE_PLACE = "It was cancelled, or its host did not start it."

private fun instant(iso: String?) = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

/** When the host may start it: [START_EARLY] before its time. Null when the time is not known. */
fun startOpensAt(scheduledFor: String?): Instant? = instant(scheduledFor)?.minus(START_EARLY)

/** Whether Start now is offered at [now]. With no time known, the API decides. */
fun mayStartNow(scheduledFor: String?, now: Instant): Boolean = startOpensAt(scheduledFor)?.let { now >= it } ?: true

private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** "Fri, 8 Jan, 7:00 pm": a day and a time on the 12-hour clock, in the reader's time zone. */
fun scheduleLabel(at: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val local = at.toLocalDateTime(zone)
    return "${DAYS[local.date.dayOfWeek.ordinal]}, ${local.date.day} ${MONTHS[local.date.month.ordinal]}, ${clock(local.hour, local.minute)}"
}

fun scheduleLabel(iso: String?, zone: TimeZone = TimeZone.currentSystemDefault()): String? = instant(iso)?.let { scheduleLabel(it, zone) }

/** The line over a scheduled Gist's title: "Starts Fri, 8 Jan, 7:00 pm". */
fun startsLine(scheduledFor: String?, zone: TimeZone = TimeZone.currentSystemDefault()): String =
    scheduleLabel(scheduledFor, zone)?.let { "Starts $it" } ?: "Not started yet"

/** The host's note before Start now is offered. */
fun startOpensLine(scheduledFor: String?, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val from = startOpensAt(scheduledFor)?.let { "You can start it from ${scheduleLabel(it, zone)}. " } ?: ""
    return "${from}It does not start by itself. If you have not started it an hour after the time, it ends and those waiting are told."
}

/** For the host: how many members asked to be told when it starts. */
fun reminderCountLabel(count: Int): String = when {
    count <= 0 -> "Nobody has asked for a reminder yet."
    count == 1 -> "1 member wants a reminder."
    else -> "${grouped(count)} members want a reminder."
}

/** Under Remind me / Reminder set. */
fun reminderHint(reminded: Boolean): String =
    if (reminded) "You will get a notification when the host starts it. Tap Reminder set to take it away."
    else "Tap Remind me to get a notification when the host starts it."

/** What the host is asked before cancelling, with who will be told. */
fun cancelGistText(reminders: Int?): String {
    val text = "The Gist ends before it starts, and cannot be started again."
    val count = reminders ?: 0
    return when {
        count <= 0 -> text
        count == 1 -> "$text 1 member who asked for a reminder is told."
        else -> "$text ${grouped(count)} members who asked for a reminder are told."
    }
}

/** The line under a Coming up title: "Fri, 8 Jan, 7:00 pm · Hosted by Ada · in Lagos". */
fun upcomingLine(gist: UpcomingGist, zone: TimeZone = TimeZone.currentSystemDefault()): String =
    listOfNotNull(scheduleLabel(gist.scheduledFor, zone), "Hosted by ${gist.host.name}", gist.community?.let { "in ${it.name}" }).joinToString(" · ")

/**
 * A `gist_reminder` notification, after who did it (the host): "’s Gist has
 * started: Jollof wars", "moved their Gist to Fri, 8 Jan, 7:00 pm: Jollof wars".
 * Words that start with "’s" join the name with no space ([withWho]).
 */
fun gistReminderWords(detail: String?, gist: NotificationGist?, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val title = gist?.title?.trim()?.takeIf { it.isNotEmpty() }?.let { ": $it" } ?: ""
    return when (detail) {
        "started" -> "’s Gist has started$title"
        "moved" -> "moved their Gist to ${scheduleLabel(gist?.scheduledFor, zone) ?: "a new time"}$title"
        "cancelled" -> "cancelled their Gist$title"
        "missed" -> "’s Gist did not take place$title"
        else -> "has news about their Gist$title"
    }
}

/** [who] and what they did, as one sentence: "Ada’s Gist has started", "Ada cancelled their Gist". */
fun withWho(who: String, words: String) = if (words.startsWith("’")) "$who$words" else "$who $words"

/** Where a `gist_reminder` card leads: into the room while it is live, else to the Gist's page. */
fun gistReminderAction(gist: NotificationGist?) = if (gist?.status == "live") "Join the Gist" else "View the Gist"

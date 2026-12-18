package ng.heynaija.app.gists

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import ng.heynaija.app.api.GistCommunity
import ng.heynaija.app.api.GistView
import ng.heynaija.app.api.GistViewer
import ng.heynaija.app.api.Person
import ng.heynaija.app.api.UpcomingGist

private val lagos = TimeZone.of("Africa/Lagos")

/** Friday 8 January 2027, 7:00 pm in Lagos. */
private const val AT = "2027-01-08T18:00:00.000Z"

private val host = Person("h1", "ada", "Ada")

private fun view(status: String, role: String? = null, startedAt: String? = null) =
    GistView(id = "g1", title = "Jollof wars", status = status, host = host, startedAt = startedAt, scheduledFor = AT, viewer = GistViewer(role))

class ScheduledGistsTest {
    @Test
    fun startNowIsOfferedFromFifteenMinutesBeforeTheTime() {
        val time = Instant.parse(AT)
        assertFalse(mayStartNow(AT, time - 16.minutes))
        assertFalse(mayStartNow(AT, time - 15.minutes - 1.seconds))
        assertTrue(mayStartNow(AT, time - 15.minutes))
        assertTrue(mayStartNow(AT, time))
        // Late is still allowed, until the server ends it an hour after.
        assertTrue(mayStartNow(AT, time + 59.minutes))
        assertEquals(time - 15.minutes, startOpensAt(AT))
        // With no time known, the API decides.
        assertTrue(mayStartNow(null, time))
    }

    @Test
    fun timesReadAsADayAndATwelveHourClockInTheReadersZone() {
        assertEquals("Fri, 8 Jan, 7:00 pm", scheduleLabel(AT, lagos))
        assertEquals("Fri, 8 Jan, 6:00 pm", scheduleLabel(AT, TimeZone.UTC))
        assertEquals("Sat, 9 Jan, 12:05 am", scheduleLabel("2027-01-08T23:05:00Z", lagos))
        assertEquals("Starts Fri, 8 Jan, 7:00 pm", startsLine(AT, lagos))
    }

    @Test
    fun theHostIsToldWhenStartNowOpensAndThatItDoesNotStartByItself() {
        assertEquals(
            "You can start it from Fri, 8 Jan, 6:45 pm. It does not start by itself. If you have not started it an hour after the time, it ends and those waiting are told.",
            startOpensLine(AT, lagos),
        )
    }

    @Test
    fun theReminderCountInWords() {
        assertEquals("Nobody has asked for a reminder yet.", reminderCountLabel(0))
        assertEquals("1 member wants a reminder.", reminderCountLabel(1))
        assertEquals("2 members want a reminder.", reminderCountLabel(2))
        assertEquals("1,204 members want a reminder.", reminderCountLabel(1204))
    }

    @Test
    fun theLineUnderRemindMeSaysWhatItDoes() {
        assertEquals("Tap Remind me to get a notification when the host starts it.", reminderHint(false))
        assertEquals("You will get a notification when the host starts it. Tap Reminder set to take it away.", reminderHint(true))
    }

    @Test
    fun cancellingSaysWhoWillBeTold() {
        val ends = "The Gist ends before it starts, and cannot be started again."
        assertEquals(ends, cancelGistText(null))
        assertEquals(ends, cancelGistText(0))
        assertEquals("$ends 1 member who asked for a reminder is told.", cancelGistText(1))
        assertEquals("$ends 3 members who asked for a reminder are told.", cancelGistText(3))
    }

    @Test
    fun theComingUpLineGivesTheTimeTheHostAndTheCommunity() {
        val gist = UpcomingGist("g1", "Jollof wars", host, scheduledFor = AT)
        assertEquals("Fri, 8 Jan, 7:00 pm · Hosted by Ada", upcomingLine(gist, lagos))
        assertEquals(
            "Fri, 8 Jan, 7:00 pm · Hosted by Ada · in Lagos",
            upcomingLine(gist.copy(community = GistCommunity("c1", "lagos", "Lagos")), lagos),
        )
        assertEquals("Fri, 8 Jan, 7:00 pm · Hosted by @tunde", upcomingLine(gist.copy(host = Person("h2", "tunde")), lagos))
    }

    @Test
    fun aScheduledGistIsNotLive() {
        // Before, every status but "ended" showed as LIVE, with a Join that failed.
        assertEquals(Phase.Scheduled, phaseFor("scheduled"))
        assertEquals(Phase.Prejoin, phaseFor("live"))
        assertEquals(Phase.Ended, phaseFor("ended"))
        // No room controls on a scheduled Gist, even for its host.
        assertEquals(GistControls(), controlsFor(view("scheduled", role = "host")))
        // Nothing announced or ended while it waits to start.
        val applied = applyView("listener", "scheduled", view("scheduled", role = "listener"))
        assertFalse(applied.ended)
        assertEquals(null, applied.announcement)
        // A join it refused because it has not started is not an error to retry.
        assertEquals(JoinFailure.NotStarted, joinFailure(409, "not_started"))
    }

    @Test
    fun anEndedGistThatNeverStartedDidNotTakePlace() {
        val never = view("ended")
        assertTrue(didNotTakePlace(never))
        assertEquals("This Gist did not take place", endedHeading(never))
        val held = view("ended", startedAt = "2027-01-08T18:02:00.000Z")
        assertFalse(didNotTakePlace(held))
        assertEquals("This Gist has ended", endedHeading(held))
        // Not yet started is not "did not take place".
        assertFalse(didNotTakePlace(view("scheduled")))
    }

    @Test
    fun theHostIsKnownByRoleOrById() {
        assertTrue(isHostOf(view("scheduled", role = "host"), null))
        assertTrue(isHostOf(view("scheduled"), "h1"))
        assertFalse(isHostOf(view("scheduled", role = "listener"), "m1"))
        assertFalse(isHostOf(view("scheduled"), null))
    }
}

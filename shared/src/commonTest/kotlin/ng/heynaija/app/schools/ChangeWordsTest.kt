package ng.heynaija.app.schools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.ChangeMerge
import ng.heynaija.app.api.ChangeValue
import ng.heynaija.app.api.MergeSide
import ng.heynaija.app.api.SchoolChange
import ng.heynaija.app.api.SchoolPage
import ng.heynaija.app.api.SchoolName
import ng.heynaija.app.api.SchoolPlace
import ng.heynaija.app.api.SchoolRef
import ng.heynaija.app.api.SchoolShortForm
import ng.heynaija.app.platform.CountryNames
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

class ChangeWordsTest {
    private val countries = CountryNames { if (it == "GH") "Ghana" else null }

    private val eleyi = ChangeValue(country = "NG", state = "osun", lga = "ife-central", town = "Eleyi", stateName = "Osun", lgaName = "Ife Central")

    private fun change(what: String, before: ChangeValue?, after: ChangeValue?, status: String = "waiting") =
        SchoolChange(id = "c1", school = SchoolRef("sda", "SDA"), what = what, before = before, after = after, status = status)

    @Test
    fun titlesSayWhatChanges() {
        val name = ChangeValue(name = "Adventist Grammar School", fromYear = 1976, toYear = 1989)
        val short = ChangeValue(name = "SDA", shortForm = true)
        assertEquals("New name", changeTitle(change("name", null, name)))
        assertEquals("Name removal", changeTitle(change("name", name, null)))
        assertEquals("Name change", changeTitle(change("name", name, name.copy(toYear = 1990))))
        assertEquals("New short form", changeTitle(change("name", null, short)))
        assertEquals("Short form change", changeTitle(change("name", short, short.copy(name = "SDA Eleyi"))))
        // A short form made a full name is a name change.
        assertEquals("Name change", changeTitle(change("name", short, name)))
        assertEquals("New place", changeTitle(change("site", null, eleyi)))
        assertEquals("Place removal", changeTitle(change("site", eleyi, null)))
        assertEquals("Place change", changeTitle(change("site", eleyi, eleyi.copy(landmark = "the old market"))))
        assertEquals("Details change", changeTitle(change("details", ChangeValue(kind = "primary_school"), ChangeValue(kind = "secondary_school"))))
        assertEquals("Same school as another", changeTitle(change("merge", null, ChangeValue(from = "SDA", into = "Adventist"))))
        assertEquals("Undo of a merge", changeTitle(change("merge", ChangeValue(from = "SDA", into = "Adventist"), null)))
        // An undo puts back what its change replaced: the undo of a new name removes it.
        assertEquals("Undo of a new name", changeTitle(change("name", name, null).copy(undoes = "c0")))
        assertEquals("Undo of a place change", changeTitle(change("site", eleyi, eleyi.copy(town = "Ife")).copy(undoes = "c0")))
        assertEquals("Undo of a merge", changeTitle(change("merge", ChangeValue(from = "SDA", into = "Adventist"), null).copy(undoes = "c0")))
    }

    @Test
    fun rowsShowBeforeAndAfter() {
        val old = ChangeValue(name = "Adventist Grammar School", fromYear = 1976, toYear = 1989)
        assertEquals(
            listOf(ChangeLine("Name", "Adventist Grammar School · 1976–1989", "Adventist Grammar School · From 1976")),
            changeRows(change("name", old, old.copy(toYear = null)), countries),
        )
        assertEquals(listOf(ChangeLine("Short form", null, "SDA (short form)")), changeRows(change("name", null, ChangeValue(name = "SDA", shortForm = true)), countries))
        assertEquals(
            listOf(ChangeLine("Place", "Eleyi, Ife Central, Osun", "Eleyi, Ife Central, Osun · near the old market · From 1980")),
            changeRows(change("site", eleyi, eleyi.copy(landmark = "the old market", fromYear = 1980)), countries),
        )
        assertEquals(
            listOf(ChangeLine("Place", null, "Accra, Ghana")),
            changeRows(change("site", null, ChangeValue(country = "GH", town = "Accra")), countries),
        )
        // Details list only what differs.
        val details = ChangeValue(kind = "secondary_school", openedYear = null, operating = "open")
        assertEquals(
            listOf(ChangeLine("Year opened", "Not given", "1976"), ChangeLine("Open or closed", "Still open", "Closed in 2011")),
            changeRows(change("details", details, details.copy(openedYear = 1976, operating = "closed", closedYear = 2011)), countries),
        )
        assertEquals(
            listOf(ChangeLine("Kind", "University", "Secondary school")),
            changeRows(change("details", details.copy(kind = "university"), details), countries),
        )
        assertEquals(emptyList(), changeRows(change("merge", null, ChangeValue(from = "SDA", into = "Adventist")), countries))
        assertEquals("Not sure", operatingText("unknown", null))
        assertEquals("Closed", operatingText("closed", null))
    }

    @Test
    fun mergesSayWhichSchoolJoinsWhich() {
        val merge = change("merge", null, ChangeValue(from = "SDA Eleyi", into = "Adventist")).copy(
            merge = ChangeMerge(SchoolRef("sda-eleyi", "SDA Eleyi"), SchoolRef("adventist", "Adventist"), listOf(MergeSide("sda-eleyi", "SDA Eleyi", 1, 0, 1))),
        )
        assertEquals("“SDA Eleyi” and “Adventist” are the same school. “SDA Eleyi” becomes part of “Adventist”.", mergeText(merge))
        assertEquals(
            "“SDA Eleyi” becomes a school of its own again, apart from “Adventist”. Members who came from it move back.",
            mergeText(merge.copy(after = null, undoes = "c0")),
        )
        assertNull(mergeText(change("name", null, ChangeValue(name = "SDA"))))
        assertEquals("Yes 1 (1 needed) · No 0", mergeSideText(MergeSide(yes = 1, no = 0, needed = 1)))
        assertEquals("Yes 3 · No 2", mergeSideText(MergeSide(yes = 3, no = 2, needed = 0)))
        assertEquals("Yes 2 · No 1", answersText(change("name", null, null).copy(yes = 2, no = 1)))
    }

    @Test
    fun waitingLinesSayWhenItIsDecided() {
        // 23:30 in London on 21 December is 00:30 on the 22nd in Lagos.
        val waiting = change("name", null, ChangeValue(name = "SDA")).copy(livesAt = "2026-12-21T23:30:00.000Z", lapsesAt = "2027-01-02T09:00:00.000Z")
        assertEquals(
            listOf(
                "It goes live on 22 December if nobody says No.",
                "It goes live sooner if another member says Yes.",
                "It lapses on 2 January if it is not decided by then.",
            ),
            waitingText(waiting),
        )
        assertEquals(
            listOf("Someone said No, so it needs more Yes than No answers.", "It lapses on 2 January if it is not decided by then."),
            waitingText(waiting.copy(livesAt = null)),
        )
        val merge = change("merge", null, ChangeValue(from = "A", into = "B")).copy(livesAt = "2026-12-26T09:00:00.000Z")
        assertEquals(
            listOf("It goes live on 26 December if nobody at either school says No.", "It goes live sooner once each school has enough Yes answers."),
            waitingText(merge),
        )
        assertEquals(listOf("Someone said No, so each school needs more Yes than No answers."), waitingText(merge.copy(livesAt = null)))
        assertEquals(emptyList(), waitingText(waiting.copy(status = "live")))
    }

    @Test
    fun outcomesAndYourPart() {
        val lapsed = change("name", null, ChangeValue(name = "SDA"), status = "lapsed")
        assertEquals("It did not get enough answers in 14 days.", outcomeText(lapsed.copy(lapseReason = "expired")))
        assertEquals("More members said No than Yes.", outcomeText(lapsed.copy(lapseReason = "refused")))
        assertEquals("What it changes was changed first.", outcomeText(lapsed.copy(lapseReason = "outdated")))
        assertEquals("Site moderators locked the school’s details.", outcomeText(lapsed.copy(lapseReason = "locked")))
        assertEquals("The school became part of another school.", outcomeText(lapsed.copy(lapseReason = "merged")))
        assertEquals("It was not made.", outcomeText(lapsed))
        assertEquals("You withdrew it.", outcomeText(lapsed.copy(status = "withdrawn", yours = true)))
        assertEquals("The member who suggested it withdrew it.", outcomeText(lapsed.copy(status = "withdrawn")))
        assertEquals("A later change undid it.", outcomeText(lapsed.copy(status = "undone")))
        assertNull(outcomeText(lapsed.copy(status = "live")))

        val waiting = change("name", null, ChangeValue(name = "SDA"))
        assertEquals("You suggested it.", yourPartText(waiting.copy(yours = true)))
        assertEquals("You said Yes. You can change your answer while it waits.", yourPartText(waiting.copy(yourAnswer = true)))
        assertEquals("You said No.", yourPartText(waiting.copy(yourAnswer = false, status = "live")))
        assertNull(yourPartText(waiting))
        assertEquals("Waiting for answers", changeStatusLabel("waiting"))
        assertEquals("Undone", changeStatusLabel("undone"))
    }

    @Test
    fun onlySiteModeratorsSeeWhoSuggestedIt() {
        val now = Instant.parse("2026-12-19T12:00:00Z")
        val decided = change("name", null, ChangeValue(name = "SDA"), status = "live").copy(
            createdAt = "2026-12-19T09:00:00.000Z",
            decidedAt = "2026-12-19T11:00:00.000Z",
            proposedBy = "ada",
        )
        assertEquals("Suggested 3h · Decided 1h", suggestedText(decided, now, moderator = false))
        assertEquals("Suggested 3h by @ada · Decided 1h", suggestedText(decided, now, moderator = true))
        assertEquals("Suggested 3h by an account that was deleted", suggestedText(decided.copy(status = "waiting", proposedBy = null), now, moderator = true))
        assertEquals("Suggested 3h · Withdrawn 1h", suggestedText(decided.copy(status = "withdrawn"), now, moderator = false))
    }

    @Test
    fun notesAfterEachAction() {
        assertEquals("Your change is live.", doneText(ChangeDone.Suggest, "live"))
        assertEquals("Your change could not be made. It says why below.", doneText(ChangeDone.Suggest, "lapsed"))
        assertEquals("Your change waits for other members’ answers.", doneText(ChangeDone.Suggest, "waiting"))
        assertEquals("Your merge is live. The two schools are one now.", doneText(ChangeDone.Merge, "live"))
        assertEquals("Your merge waits for answers from the members of both schools.", doneText(ChangeDone.Merge, "waiting"))
        assertEquals("Your answer is saved. The change is live now.", doneText(ChangeDone.Answer, "live"))
        assertEquals("Your answer is saved. The change lapsed.", doneText(ChangeDone.Answer, "lapsed"))
        assertEquals("Your answer is saved.", doneText(ChangeDone.Answer, "waiting"))
        assertEquals("You withdrew your change.", doneText(ChangeDone.Withdraw, "withdrawn"))
        assertEquals("Your undo waits for other members’ answers.", doneText(ChangeDone.Undo, "waiting"))
        assertEquals("Undone at once. It is written to the moderation log.", doneText(ChangeDone.UndoNow, "undone"))
        assertEquals("The school’s details are locked. Changes that were waiting lapsed.", doneText(ChangeDone.Lock, null))
        assertEquals("The school’s details are unlocked.", doneText(ChangeDone.Unlock, null))
    }

    @Test
    fun refusalsUseTheApisWords() {
        fun refused(status: Int, code: String?, message: String) =
            ApiException(status, code, message, buildJsonObject { if (code != null) put("code", JsonPrimitive(code)); put("message", JsonPrimitive(message)) })
        assertEquals(
            "Only one change at a time can wait for this.",
            actRefusal(refused(409, "waiting", "Only one change at a time can wait for this."), ChangeAct.Yes),
        )
        assertEquals(SUGGESTED_TOO_MANY, actRefusal(refused(429, "rate_limited", "Too many requests"), ChangeAct.Undo))
        assertEquals(TOO_FAST, actRefusal(refused(429, "rate_limited", "Too many requests"), ChangeAct.No))
        assertEquals("You can suggest 10 changes a day.", changeRefusal(refused(429, "too_many_changes", "You can suggest 10 changes a day."), "x"))
        assertEquals("Could not send it. Try again in a moment.", changeRefusal(refused(502, null, "Bad gateway"), "x"))
        assertEquals("Could not do that. Go back and try again.", actRefusal(refused(400, null, "✖ Invalid input"), ChangeAct.Withdraw))
        assertEquals("Could not send it. Check your connection and try again.", changeRefusal(IllegalStateException(), "x"))
        assertEquals("You have reported this school already. A moderator will look at it.", ng.heynaija.app.report.reportSchoolWords(
            refused(409, "already_reported", "You have reported this school already. A moderator will look at it."),
        ))
        assertEquals("You have sent a lot of reports. Please try again later.", ng.heynaija.app.report.reportSchoolWords(refused(429, null, "Too many")))
        assertEquals("Choose a reason and try again.", ng.heynaija.app.report.reportSchoolWords(refused(400, null, "✖ reason")))
    }

    @Test
    fun theSameSchoolSearchSaysWhereItLooks() {
        val osun = SchoolPlace(country = "NG", state = "osun", town = "Eleyi", stateName = "Osun")
        assertEquals("schools in Osun State", searchArea(osun, countries))
        assertEquals("schools in the Federal Capital Territory", searchArea(osun.copy(state = "fct", stateName = "Federal Capital Territory"), countries))
        assertEquals("schools in Ghana", searchArea(SchoolPlace(country = "GH", town = "Accra"), countries))
        assertEquals("schools in Nigeria", searchArea(null, countries))
        assertEquals("schools in Nigeria", searchArea(osun.copy(stateName = null), countries))
    }

    @Test
    fun theFormsListNamesThenShortForms() {
        val school = SchoolPage(
            slug = "sda",
            names = listOf(SchoolName("n1", "Seventh-day Adventist Secondary School", 1990, null), SchoolName("", "No id", null, null)),
            shortForms = listOf(SchoolShortForm("s1", "SDA"), SchoolShortForm("", "Old")),
        )
        val choices = nameChoices(school)
        // A name from an older server, with no id, cannot be chosen.
        assertEquals(listOf("n1", "s1"), choices.map { it.id })
        assertEquals(listOf("Seventh-day Adventist Secondary School · From 1990", "SDA (short form)"), choices.map(::nameLabel))
        assertEquals("Eleyi, Ife Central, Osun · 1980–1999", placeLabel(eleyi.asPlace().copy(fromYear = 1980, toYear = 1999), countries))
    }

    @Test
    fun formsSayWhatToFixFirst() {
        val name = NameForm()
        assertEquals("Give the name.", name.input().exceptionOrNull()?.message)
        name.name = "Adventist Grammar School"
        name.fromYear = "76"
        assertEquals(YEARS_WORDS, name.input().exceptionOrNull()?.message)
        // A short form has no years, whatever was typed.
        name.shortForm = true
        assertEquals(ng.heynaija.app.api.NameInput("Adventist Grammar School", true, null, null), name.input().getOrNull())

        val site = SiteForm()
        assertEquals("Choose the state it is in.", site.input().exceptionOrNull()?.message)
        site.fill(eleyi.asPlace().copy(landmark = " the old market ", fromYear = 1980))
        val input = site.input().getOrNull()
        assertEquals(ng.heynaija.app.api.SiteInput("NG", "osun", "ife-central", "Eleyi", "the old market", 1980, null), input)

        val details = DetailsForm()
        details.operating = "closed"
        details.closedYear = "20111"
        assertEquals("Give the year it closed, like 2011, or leave it empty.", details.input().exceptionOrNull()?.message)
        details.closedYear = ""
        details.openedYear = "abc"
        assertEquals("Give the year it opened, like 1976, or leave it empty.", details.input().exceptionOrNull()?.message)
        details.openedYear = "1976"
        assertEquals(ng.heynaija.app.api.ChangeInput.Details("secondary_school", 1976, "closed", null), details.input().getOrNull())
        // The closed year goes only with a school that closed.
        details.operating = "open"
        details.closedYear = "2011"
        assertEquals(ng.heynaija.app.api.ChangeInput.Details("secondary_school", 1976, "open", null), details.input().getOrNull())
    }
}

package ng.heynaija.app.schools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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

class SchoolsTest {
    private val countries = CountryNames { code -> mapOf("GH" to "Ghana", "GB" to "United Kingdom", "AX" to "Åland Islands", "CI" to "Côte d’Ivoire")[code] }

    @Test
    fun whoIsWhoReadsAsOneLineAndGoesOnlyFromTheSchoolsPage() {
        assertEquals("Ada Nwosu · SS3B", whoIsWhoText("Ada Nwosu", "SS3B"))
        assertEquals("SS3B", whoIsWhoText(null, " SS3B "))
        assertEquals("Ada Nwosu", whoIsWhoText("Ada Nwosu", ""))
        assertNull(whoIsWhoText(" ", null))
        assertEquals("Class or house", classOrCourseLabel("primary_school"))
        assertEquals("Class or house", classOrCourseLabel("secondary_school"))
        assertEquals("For example, Primary 6A or Blue House.", classOrCourseHint("primary_school"))
        assertEquals("Course or department", classOrCourseLabel("university"))

        val form = YearsForm()
        form.fill(SchoolEntry(2003, 2009, false, null, FINDABLE_YEARS, knownAs = "Ada Nwosu", classOrCourse = null))
        assertEquals("Ada Nwosu", form.knownAs)
        assertEquals("", form.classOrCourse)
        form.knownAs = "  Ada  "
        // From a school's page: both go, blank to empty them.
        assertEquals("Ada", form.entry(whoIsWho = true)!!.knownAs)
        assertEquals("", form.entry(whoIsWho = true)!!.classOrCourse)
        // From anywhere else: left out, so they stay as they are.
        assertNull(form.entry()!!.knownAs)
        assertNull(form.entry()!!.classOrCourse)
    }

    @Test
    fun countsSayAFewForOneOrTwoAndNeverInventANumber() {
        assertEquals("A few people", peopleText(People.AFew))
        assertEquals("No one yet", peopleText(People.None))
        assertEquals("3 people", peopleText(People.Count(3)))
        assertEquals("1,234 people", peopleText(People.Count(1234)))
        assertEquals("1,234,567", grouped(1234567))
        assertEquals("999", grouped(999))
    }

    @Test
    fun yearsReadAsTheWebWritesThem() {
        assertEquals("2003–2009", yearsText(2003, 2009, leftEarly = false))
        assertEquals("2009", yearsText(2009, 2009, leftEarly = false))
        assertEquals("2003–2006 (left early)", yearsText(2003, 2006, leftEarly = true))
        assertEquals("1976–2003", spanText(1976, 2003))
        assertEquals("From 1976", spanText(1976, null))
        assertEquals("Until 1975", spanText(null, 1975))
        assertEquals("1990", spanText(1990, 1990))
        assertNull(spanText(null, null))
        assertEquals("Closed in 2011", closedText(2011))
        assertEquals("Closed", closedText(null))
        assertEquals("Opened in 1976 · Still open", aboutYearsText(1976, "open", null))
        assertEquals("Closed in 2011", aboutYearsText(null, "closed", 2011))
        assertNull(aboutYearsText(null, "unknown", null))
    }

    @Test
    fun aYearFieldKeepsFourDigits() {
        assertEquals("2009", yearInput("2009"))
        assertEquals("2009", yearInput("20a09 "))
        assertEquals("2009", yearInput("200912"))
        assertEquals(2009, yearOf(" 2009 "))
        assertNull(yearOf("209"))
        assertNull(yearOf(""))
    }

    @Test
    fun placesReadAsTheWebWritesThem() {
        val ng = SchoolPlace(country = "NG", state = "osun", lga = "ife-central", town = "Eleyi", stateName = "Osun", lgaName = "Ife Central")
        assertEquals("Eleyi, Ife Central, Osun", placeText(ng, countries))
        // A town named like its LGA says it once.
        assertEquals("Ife Central, Osun", placeText(ng.copy(town = "Ife Central"), countries))
        assertEquals("Osun", placeText(ng.copy(town = "", lgaName = null), countries))
        // The public lists write some towns with their state.
        assertEquals("Yaba, Lagos", placeText(ng.copy(town = "Yaba, Lagos", lgaName = null, stateName = "Lagos"), countries))
        assertEquals("Accra, Ghana", placeText(SchoolPlace(country = "GH", town = "Accra"), countries))
        // A code the phone has no name for shows as the code, as on the web.
        assertEquals("Somewhere, ZZ", placeText(SchoolPlace(country = "ZZ", town = "Somewhere"), countries))
        assertEquals(
            "Eleyi, Ife Central, Osun · near the old market · From 1980",
            placeLine(ng.copy(landmark = "the old market", fromYear = 1980), countries),
        )
        assertEquals("Secondary school · Eleyi, Ife Central, Osun · Closed in 2011", aboutLine("secondary_school", ng, "closed", 2011, countries))
        assertEquals("University", aboutLine("university", null, "open", null, countries))
    }

    @Test
    fun countriesAreInEnglishOrderWithoutNigeria() {
        val choices = countryChoices(listOf("NG", "GH", "GB", "AX", "CI"), countries)
        assertEquals(listOf("AX", "CI", "GH", "GB"), choices.map { it.first })
        assertEquals("Åland Islands", choices.first().second)
    }

    @Test
    fun searchResultsCountOthersAndNeverYou() {
        val school = SchoolResult(slug = "sda", name = "SDA Eleyi", people = People.Count(12))
        assertEquals("12 people added it", resultPeople(school, null))
        assertEquals("12 people from 2009", resultPeople(school, 2009))
        assertEquals("A few people besides you added it", resultPeople(school.copy(people = People.AFew, mine = true), null))
        assertEquals("A few people from 2009 besides you", resultPeople(school.copy(people = People.AFew, mine = true), 2009))
        assertEquals("No one has added it yet", resultPeople(school.copy(people = People.None), null))
        assertEquals("No one else has added it yet", resultPeople(school.copy(people = People.None, mine = true), null))
        assertEquals("No one from 2009 yet", resultPeople(school.copy(people = People.None), 2009))
        assertEquals("No one else from 2009 yet", resultPeople(school.copy(people = People.None, mine = true), 2009))
        assertEquals("No one has added it yet.", membersText(People.None, mine = false))
        assertEquals("No one else has added it yet.", membersText(People.None, mine = true))
        assertEquals("A few people besides you have added it.", membersText(People.AFew, mine = true))
        assertEquals("40 people have added it.", membersText(People.Count(40), mine = false))
    }

    @Test
    fun theListsAMemberGetsFollowTheirEntry() {
        // Everyone gets Around your years; the set only if they finished; the rest of the school only if they let all of it find them.
        assertEquals(listOf(PeopleList.Set, PeopleList.Years), peopleListsFor(leftEarly = false, findable = FINDABLE_YEARS))
        assertEquals(listOf(PeopleList.Years), peopleListsFor(leftEarly = true, findable = FINDABLE_YEARS))
        assertEquals(listOf(PeopleList.Set, PeopleList.Years, PeopleList.School), peopleListsFor(leftEarly = false, findable = FINDABLE_SCHOOL))
        assertEquals(listOf(PeopleList.Years, PeopleList.School), peopleListsFor(leftEarly = true, findable = FINDABLE_SCHOOL))
        assertEquals(listOf(PeopleList.Set, PeopleList.Years), peopleListsFor(leftEarly = false, findable = FINDABLE_ONLY_ME))
        // Someone who left early and picked the set they were in has one (ADR 0051).
        assertEquals(listOf(PeopleList.Set, PeopleList.Years), peopleListsFor(leftEarly = true, findable = FINDABLE_YEARS, setYear = 2009))
    }

    @Test
    fun yourSetIsTheYearYouFinishedOrTheOneYouPicked() {
        assertEquals(2009, setYearOf(SchoolEntry(2003, 2009, false)))
        assertEquals(2009, setYearOf(SchoolEntry(2003, 2010, false, setYear = 2009)))
        assertNull(setYearOf(SchoolEntry(2003, 2007, true)))
        assertEquals(2009, setYearOf(SchoolEntry(2003, 2007, true, setYear = 2009)))

        val form = YearsForm()
        form.fill(SchoolEntry(2003, 2007, true, null, FINDABLE_YEARS, setYear = 2009))
        assertEquals("2009", form.setYear)
        // The set always goes from the form: what is there, or null to clear it.
        assertEquals(2009, form.entry()!!.setYear)
        assertTrue(form.entry()!!.sendSets)
        form.setYear = ""
        assertNull(form.entry()!!.setYear)
        assertTrue(form.entry()!!.sendSets)
        assertNull(form.setProblem())
        // Not a year: said before anything goes.
        form.setYear = "20"
        assertEquals(SET_YEAR_NEEDED, form.setProblem())
        assertNull(form.entry())
        // An entry read from the API is not sent with its set unless the form says so.
        assertFalse(SchoolEntry(2003, 2009, false, setYear = 2008).sendSets)
    }

    @Test
    fun aMemberCanBeInTwoSets() {
        // Their set and their other set, oldest first; none when they left early with no set.
        assertEquals(listOf(2009), setsOf(SchoolEntry(2003, 2009, false)))
        assertEquals(listOf(2009, 2010), setsOf(SchoolEntry(2003, 2010, false, otherSetYear = 2009)))
        assertEquals(listOf(2008, 2009), setsOf(SchoolEntry(2003, 2007, true, setYear = 2009, otherSetYear = 2008)))
        assertEquals(listOf(2009), setsOf(SchoolEntry(2003, 2009, false, otherSetYear = 2009)))
        assertEquals(emptyList<Int>(), setsOf(SchoolEntry(2003, 2007, true)))
        // A screen names the year they finished when they are in none.
        assertEquals(listOf(2007), setsNamed(SchoolEntry(2003, 2007, true)))
        assertEquals(listOf(2009, 2010), setsNamed(SchoolEntry(2003, 2010, false, otherSetYear = 2009)))
    }

    @Test
    fun twoSetsAreNamedTogether() {
        assertEquals("Your 2009 set", yourSetsText(listOf(2009), capital = true))
        assertEquals("your 2009 set", yourSetsText(listOf(2009)))
        assertEquals("Your 2009 and 2010 sets", yourSetsText(listOf(2009, 2010), capital = true))
        assertEquals("your 2009 and 2010 sets", yourSetsText(listOf(2009, 2010)))

        val two = listOf(2009, 2010)
        assertEquals("Your 2009 and 2010 sets", peopleListTitle(PeopleList.Set, two))
        assertEquals("Around your years", peopleListTitle(PeopleList.Years, two))
        assertEquals("People in either of your sets: they finished one of those years, or were in that class.", peopleListHint(PeopleList.Set, two))
        assertEquals("Your seniors and juniors: people who were here in some of your years.", peopleListHint(PeopleList.Years, two))
        assertEquals("See all 12 from your 2009 and 2010 sets", seeAllText(PeopleList.Set, 12, two))
        assertEquals(
            "Nobody from your 2009 and 2010 sets can be shown yet. People show here once they add this school and let their years find them.",
            emptyPeopleText(PeopleList.Set, two),
        )
        assertEquals(
            "A few people from your 2009 and 2010 sets added this school. You chose Only me here, so you see who they are only once you let them see you too.",
            onlyMeText(People.AFew, People.None, two),
        )
    }

    @Test
    fun theYearsFormTakesAnOtherSet() {
        val form = YearsForm("2003", "2010")
        // Kept out of the way until asked for: empty, and nothing to clear.
        assertFalse(form.moreOpen)
        assertNull(form.entry()!!.otherSetYear)
        assertTrue(form.entry()!!.sendSets)

        form.otherSetYear = "2009"
        assertEquals(2009, form.entry()!!.otherSetYear)
        // Empty clears it.
        form.otherSetYear = " "
        assertNull(form.otherSetProblem())
        assertNull(form.entry()!!.otherSetYear)
        // Not a year: said before anything goes.
        form.otherSetYear = "201"
        assertEquals(OTHER_SET_YEAR_NEEDED, form.otherSetProblem())
        assertEquals("Give your other set as a year, like 2010, or leave it empty.", form.otherSetProblem())
        assertNull(form.setProblem())
        assertNull(form.entry())

        // An entry with an other set opens the field, filled; one without keeps it closed.
        val filled = YearsForm()
        filled.fill(SchoolEntry(2003, 2010, false, null, FINDABLE_YEARS, otherSetYear = 2009))
        assertTrue(filled.moreOpen)
        assertEquals("2009", filled.otherSetYear)
        assertEquals(2009, filled.entry()!!.otherSetYear)
        filled.fill(SchoolEntry(2003, 2010, false, null, FINDABLE_YEARS))
        assertFalse(filled.moreOpen)
        assertEquals("", filled.otherSetYear)
    }

    @Test
    fun theListsSayWhoTheyAre() {
        assertEquals("Your 2009 set", peopleListTitle(PeopleList.Set, listOf(2009)))
        assertEquals("Around your years", peopleListTitle(PeopleList.Years, listOf(2009)))
        assertEquals("Others from this school", peopleListTitle(PeopleList.School, listOf(2009)))
        assertEquals("See all 12 from your 2009 set", seeAllText(PeopleList.Set, 12, listOf(2009)))
        assertEquals("See all 1,200 around your years", seeAllText(PeopleList.Years, 1200, listOf(2009)))
        assertEquals("See all from other years", seeAllText(PeopleList.School, null, listOf(2009)))
        assertEquals("1 person", totalText(1))
        assertEquals("30 people", totalText(30))
        assertTrue(emptyPeopleText(PeopleList.Set, listOf(2009)).startsWith("Nobody from your 2009 set can be shown yet."))
        assertEquals("People in the same set as you: they finished that year, or were in that class.", peopleListHint(PeopleList.Set, listOf(2009)))
        assertEquals("You hid 1 person from your lists here.", hiddenText(1))
        assertEquals("You hid 3 people from your lists here.", hiddenText(3))
        assertEquals("Show them again", showAgainText(1))
        assertEquals("Show them all again", showAgainText(3))
        assertEquals("@bayo is hidden from your lists at this school. Nobody is told.", justHidText("bayo"))
    }

    @Test
    fun onlyMeSaysHowManyWithoutNames() {
        val tail = " You chose Only me here, so you see who they are only once you let them see you too."
        assertEquals("A few people from your 2009 set and 4 people from around your years added this school.$tail", onlyMeText(People.AFew, People.Count(4), listOf(2009)))
        assertEquals("4 people from around your years added this school.$tail", onlyMeText(null, People.Count(4), listOf(2009)))
        assertEquals("A few people from your 2009 set added this school.$tail", onlyMeText(People.AFew, People.None, listOf(2009)))
        assertEquals("Nobody from your years has added this school yet.$tail", onlyMeText(People.None, People.None, listOf(2009)))
    }

    @Test
    fun aFollowSaysTheTieAtTheSchool() {
        assertEquals("From your 2009 set at SDA Eleyi", schoolTieText(NotificationSchool("sda", "SDA Eleyi", "set", 2009)))
        assertEquals("From around your years at SDA Eleyi", schoolTieText(NotificationSchool("sda", "SDA Eleyi", "years", null)))
        assertEquals("From SDA Eleyi", schoolTieText(NotificationSchool("sda", "SDA Eleyi", "school", null)))
        // A tie this app does not know yet reads as the school alone.
        assertEquals("From SDA Eleyi", schoolTieText(NotificationSchool("sda", "SDA Eleyi", "something_new", null)))
    }

    @Test
    fun theWordsForChoicesAndKinds() {
        assertEquals(listOf("Anyone from this school", "My years", "Only me"), FINDABLE_CHOICES.map { it.label })
        assertEquals("Only me", findableLabel(FINDABLE_ONLY_ME))
        assertEquals("Anyone from this school", findableLabel(FINDABLE_SCHOOL))
        assertEquals("College of education", kindLabel("college_of_education"))
        assertEquals("Nursery and primary school", kindLabel("primary_school"))
        assertTrue(yearsHint("primary_school").endsWith("Add a nursery or primary school once you have finished there."))
        assertEquals("The year you finished, or the year you expect to finish.", yearsHint("university"))
        assertEquals("School", kindLabel("something_new"))
    }

    @Test
    fun aNewSchoolStartsOnAnyoneFromThisSchoolAndAnEntryKeepsItsOwnChoice() {
        // Only the forms start open (ADR 0055): an entry already there is never widened.
        assertEquals(FINDABLE_SCHOOL, YearsForm("2003", "2009").entry()!!.findable)
        val mine = YearsForm()
        mine.fill(SchoolEntry(2003, 2009, false, null, FINDABLE_ONLY_ME))
        assertEquals(FINDABLE_ONLY_ME, mine.entry()!!.findable)
        // What the API leaves out is read as the private choice.
        assertEquals(FINDABLE_ONLY_ME, SchoolEntry(2003, 2009).findable)
    }

    @Test
    fun whatWasSaidBeforeOpensWithTheForm() {
        val form = YearsForm()
        form.fill(SchoolEntry(2003, 2009, false, null, FINDABLE_SCHOOL))
        assertFalse(form.moreOpen)
        assertFalse(form.knownOpen)
        form.fill(SchoolEntry(2003, 2007, true, null, FINDABLE_SCHOOL, knownAs = "Ada Nwosu"))
        assertTrue(form.moreOpen)
        assertTrue(form.knownOpen)
    }

    @Test
    fun theWelcomeSaysTheSetAndWhoIsInItsCircle() {
        val entry = SchoolEntry(2003, 2009, false, null, FINDABLE_SCHOOL)
        assertEquals("2009 set", setsText(entry))
        assertEquals("2009 and 2010 sets", setsText(entry.copy(otherSetYear = 2010)))
        assertNull(setsText(entry.copy(leftEarly = true)))
        assertEquals("You’re in the 2009 set" to "4 people are already in your set’s circle. Say hello.", welcomeText(entry, 4, setCircle = true))
        assertEquals("1 person is already in your set’s circle. Say hello.", welcomeText(entry, 1, setCircle = true).second)
        assertEquals(
            "You’re the first one in your set’s circle. Others join it as they add the school.",
            welcomeText(entry, 0, setCircle = true).second,
        )
        // In no set (left early, none picked): the circle for all years.
        assertEquals(
            "Added to your schools" to "7 people are already in the circle for all years. Say hello.",
            welcomeText(entry.copy(leftEarly = true), 7, setCircle = false),
        )
        assertEquals("People from here show below as they add the school.", welcomeText(entry, null, setCircle = false).second)
        // Only me: never says they are in a set others see.
        assertEquals("Added to your schools", welcomeText(entry.copy(findable = FINDABLE_ONLY_ME), null, setCircle = false).first)
        assertEquals("Only you can see that you were here.", findableText(FINDABLE_ONLY_ME))
        assertEquals("Members from your years can find you.", findableText(FINDABLE_YEARS))
        assertEquals("Anyone from this school can find you.", findableText(FINDABLE_SCHOOL))
    }

    @Test
    fun refusalsAreTheApisWordsUnlessTheyAreAnInputCheck() {
        fun refusal(status: Int, code: String?, message: String?) =
            ApiException(status, code, message, buildJsonObject { if (message != null) put("message", message); if (code != null) put("code", code) })
        assertEquals(
            "You can add 3 new schools a month.",
            refusalWords(refusal(429, "too_many_new_schools", "You can add 3 new schools a month."), "Could not add it. Check each field."),
        )
        assertEquals("Could not add it. Check each field.", refusalWords(refusal(400, null, "✖ Invalid input"), "Could not add it. Check each field."))
        assertEquals("Could not add it. Check each field.", refusalWords(ApiException(400, null, null), "Could not add it. Check each field."))
        assertEquals("Fallback", refusalWords(IllegalStateException("x"), "Fallback"))
        // A second set the API refuses says why, as a refused set does.
        assertEquals(
            "Your two sets can be at most 2 years apart.",
            refusalWords(refusal(400, "other_set", "Your two sets can be at most 2 years apart."), "Could not save it. Check your years."),
        )
        // Find your set is not open: the flag is off (a 404 with no code), or the member is under 18.
        assertTrue(schoolsClosed(ApiException(404, null, "Cannot GET /v1/me/schools")))
        assertTrue(schoolsClosed(refusal(403, "adults_only", "Find your set is for members aged 18 and over.")))
        assertFalse(schoolsClosed(refusal(404, "not_found", "No such school.")))
        assertTrue(schoolMissing(refusal(404, "not_found", "No such school.")))
        assertEquals("Find your set is for members aged 18 and over.", closedWords(refusal(403, "adults_only", "Find your set is for members aged 18 and over.")))
        assertEquals(FIND_YOUR_SET_NOT_OPEN, closedWords(ApiException(404, null, null)))
    }

    @Test
    fun aRemovedSchoolLeavesANoteForFindYourSetOnce() {
        val changes = SchoolChanges()
        assertNull(changes.takeNote())
        changes.changed(note = "Removed from your schools.")
        changes.changed()
        changes.changed(note = "Your change is live.", at = NoteAt.history("sda"), changeId = "c1")
        assertEquals("Removed from your schools.", changes.takeNote()?.text)
        assertNull(changes.takeNote())
        assertNull(changes.takeNote(NoteAt.history("other")))
        assertEquals(SchoolNote("Your change is live.", "c1"), changes.takeNote(NoteAt.history("sda")))
        assertNull(changes.takeNote(NoteAt.history("sda")))
    }

    @Test
    fun aFullListSaysItIsTheFirstOfThem() {
        assertEquals("1 school found", foundText(1))
        assertEquals("4 schools found", foundText(4))
        assertEquals("The first 20 schools", foundText(20))
    }

    @Test
    fun whatWasTypedOnAddASchoolGoesToASchoolAlreadyHere() {
        val typed = YearsForm("2000", "2006", findable = "only_me").apply { setYear = "2007" }
        val there = YearsForm().apply { startFrom(typed.entry(), year = null) }
        assertEquals("2000", there.startYear)
        assertEquals("2006", there.endYear)
        assertEquals("2007", there.setYear)
        assertTrue(there.moreOpen)
        // Only me stays Only me: the form there never starts wider than what was chosen.
        assertEquals("only_me", there.findable)

        val searched = YearsForm().apply { startFrom(typed = null, year = 2009) }
        assertEquals("", searched.startYear)
        assertEquals("2009", searched.endYear)
        assertEquals(DEFAULT_FINDABLE, searched.findable)
    }
}

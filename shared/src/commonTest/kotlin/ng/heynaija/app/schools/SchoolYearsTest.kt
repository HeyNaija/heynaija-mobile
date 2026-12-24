package ng.heynaija.app.schools

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ng.heynaija.app.TabRise
import ng.heynaija.app.nav.Navigator
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.Tab
import ng.heynaija.app.ui.postButtonLift

/** Where saving your years, or removing a school, leads, and what Back finds after (ADR 0055 in the web repository). */
class SchoolYearsTest {
    private fun Navigator.routes() = stack.map { it.route }

    @Test
    fun savingGoesBackToTheSchoolsPage() {
        val navigator = Navigator()
        navigator.push(Route.Schools)
        navigator.push(Route.School("sda", year = 2009))
        navigator.push(Route.SchoolYears("sda"))
        leaveYears(navigator, "sda", YearsLeave.Saved)
        assertEquals(listOf(Route.Home, Route.Schools, Route.School("sda", year = 2009)), navigator.routes())
    }

    @Test
    fun savingFromSettingsOpensTheSchoolsPageInPlaceOfTheForm() {
        val navigator = Navigator()
        navigator.push(Route.Settings)
        navigator.push(Route.SchoolYears("sda"))
        leaveYears(navigator, "sda", YearsLeave.Saved)
        assertEquals(listOf(Route.Home, Route.Settings, Route.School("sda")), navigator.routes())
    }

    @Test
    fun removingLeadsToFindYourSetAndNeverBackToTheSchool() {
        val navigator = Navigator()
        navigator.push(Route.Schools)
        navigator.push(Route.School("sda"))
        navigator.push(Route.SchoolYears("sda"))
        leaveYears(navigator, "sda", YearsLeave.Removed)
        assertEquals(listOf(Route.Home, Route.Schools), navigator.routes())

        // Opened from a circle, with Find your set not open under it.
        navigator.push(Route.Circles)
        navigator.returnTo(Route.Home)
        navigator.push(Route.Circles)
        navigator.push(Route.School("sda"))
        navigator.push(Route.SchoolYears("sda"))
        leaveYears(navigator, "sda", YearsLeave.Removed)
        assertEquals(listOf(Route.Home, Route.Circles, Route.Schools), navigator.routes())
    }

    /** Add another school, on Your circles, opens Find your set at its search; opened any other way, it starts at the top. */
    @Test
    fun findYourSetOpensAtItsSearchOnce() {
        val changes = SchoolChanges()
        assertFalse(changes.takeToSearch())
        changes.openAtSearch()
        assertTrue(changes.takeToSearch())
        assertFalse(changes.takeToSearch())
    }

    @Test
    fun addingASchoolTheFormOfferedClosesTheForm() {
        val navigator = Navigator()
        navigator.push(Route.Schools)
        navigator.push(Route.AddSchool())
        navigator.push(Route.School("sda"))
        navigator.closeUnder { it is Route.AddSchool }
        assertEquals(listOf(Route.Home, Route.Schools, Route.School("sda")), navigator.routes())
        // Only what is right under it, and never a tab's own screen.
        navigator.closeUnder { it is Route.AddSchool }
        navigator.closeUnder { true }
        assertEquals(listOf(Route.Home, Route.School("sda")), navigator.routes())
    }

    /** The same screen opens in any tab; the button only has to clear the curve of the last two. */
    @Test
    fun thePostButtonClearsTheTabBarsCurve() {
        assertEquals(TabRise, postButtonLift(Tab.Me))
        assertEquals(TabRise, postButtonLift(Tab.Notifications))
        for (tab in listOf(Tab.Home, Tab.Search, Tab.Communities)) assertEquals(0.dp, postButtonLift(tab))
    }
}

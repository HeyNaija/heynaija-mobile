package ng.heynaija.app.schools

import kotlin.test.Test
import kotlin.test.assertEquals
import ng.heynaija.app.platform.of
import ng.heynaija.app.platform.systemCountryNames

/** The phone's own names for countries: java.util.Locale on Android, NSLocale on iOS. */
class CountryNamesTest {
    @Test
    fun thePhoneNamesCountriesInEnglish() {
        val names = systemCountryNames()
        assertEquals("Ghana", names.of("GH"))
        assertEquals("Nigeria", names.of("NG"))
        assertEquals("United Kingdom", names.of("GB"))
        // A code with no name shows as itself, as on the web.
        assertEquals("Q1", names.of("Q1"))
    }
}

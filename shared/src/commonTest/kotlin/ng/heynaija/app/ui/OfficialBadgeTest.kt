package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OfficialBadgeTest {
    @Test
    fun aboutThisAccountLeadsToKekesPageOnTheServerInUse() {
        assertEquals("https://heynaija.ng/about/keke", officialAboutPage("keke", "https://heynaija.ng"))
        assertEquals("https://staging.heynaija.ng/about/keke", officialAboutPage("keke_hn", "https://staging.heynaija.ng"))
    }

    @Test
    fun aboutThisAccountLeadsToThePromiseBooksMethodPage() {
        assertEquals("https://heynaija.ng/about/promises", officialAboutPage("promisebook", "https://heynaija.ng"))
        assertEquals("https://staging.heynaija.ng/about/promises", officialAboutPage("promisebook_hn", "https://staging.heynaija.ng"))
    }

    @Test
    fun aboutThisAccountLeadsToAnyOtherAccountsProfile() {
        for (handle in listOf("arbiter", "keke2", "kekee", "Keke_hn_bot", "promisebook2", "PromiseBook")) {
            assertNull(officialAboutPage(handle, "https://heynaija.ng"), handle)
        }
    }

    @Test
    fun thePromiseBookSaysPeopleWriteIt() {
        assertEquals("Official: written by HeyNaija’s moderators.", officialCardLine("promisebook"))
        assertEquals("Official account", officialAccountLabel("promisebook_hn"))
        for (handle in listOf("keke", "arbiter")) {
            assertEquals("Automated: nobody signs in to it.", officialCardLine(handle))
            assertEquals("Automated account", officialAccountLabel(handle))
        }
    }
}

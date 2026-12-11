package ng.heynaija.app.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WelcomeNameTest {
    @Test
    fun aNewNameIsSavedTrimmed() {
        assertEquals("Ngozi Okafor", welcomeNameToSave("  Ngozi Okafor ", null))
        assertEquals("Ngozi", welcomeNameToSave("Ngozi", "Ngozi O."))
    }

    @Test
    fun theNameTheyHaveSavesNothing() {
        assertNull(welcomeNameToSave("", null))
        assertNull(welcomeNameToSave("   ", null))
        assertNull(welcomeNameToSave("Ngozi ", "Ngozi"))
    }

    @Test
    fun clearingANameSavesJustTheHandle() {
        assertEquals("", welcomeNameToSave(" ", "Ngozi"))
    }

    @Test
    fun theFlowHasThreeSteps() {
        assertEquals(3, WELCOME_STEPS)
        assertEquals(50, WELCOME_NAME_MAX)
    }
}

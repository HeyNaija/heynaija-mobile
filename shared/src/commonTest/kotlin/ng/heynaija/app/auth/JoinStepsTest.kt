package ng.heynaija.app.auth

import kotlin.test.Test
import kotlin.test.assertEquals

class JoinStepsTest {
    @Test
    fun anInviteAndTheBoxShareTheFirstPage() {
        assertEquals(listOf(JoinStep.Start, JoinStep.Account), joinSteps(needsInvite = true, asksBirthDate = false))
    }

    @Test
    fun anInviteThenADateOfBirth() {
        assertEquals(listOf(JoinStep.Start, JoinStep.Age, JoinStep.Account), joinSteps(needsInvite = true, asksBirthDate = true))
    }

    @Test
    fun withNoInviteTheFirstPageHasOnlyTheBox() {
        assertEquals(listOf(JoinStep.Start, JoinStep.Account), joinSteps(needsInvite = false, asksBirthDate = false))
    }

    @Test
    fun withNoInviteAndADateOfBirthJoiningOpensOnTheDate() {
        // The first page would have nothing on it, so it is left out.
        assertEquals(listOf(JoinStep.Age, JoinStep.Account), joinSteps(needsInvite = false, asksBirthDate = true))
    }
}

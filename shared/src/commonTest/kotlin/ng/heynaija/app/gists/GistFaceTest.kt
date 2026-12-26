package ng.heynaija.app.gists

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import ng.heynaija.app.api.GistSpeaker
import ng.heynaija.app.api.GistView
import ng.heynaija.app.api.Person

class GistFaceTest {
    private val view = GistView(
        id = "g", title = "Jollof", status = "live", host = Person("1", "ada"),
        speakers = listOf(GistSpeaker("2", "bisi"), GistSpeaker("3", "chidi")),
    )

    private fun state(vararg speaking: String, mics: Set<String> = setOf("1", "2", "3")) =
        GistState(view = view, speaking = speaking.toSet(), mics = mics)

    @Test fun nobodyTalking() = assertNull(talking(view, state(), null))

    @Test fun showsWhoIsTalking() = assertEquals("2", talking(view, state("2"), null)?.id)

    @Test fun theHostTalksToo() = assertEquals("1", talking(view, state("1"), null)?.id)

    @Test fun staysWithTheOneShowing() = assertEquals("3", talking(view, state("2", "3"), showing = "3")?.id)

    @Test fun movesOnWhenTheyStop() = assertEquals("2", talking(view, state("2"), showing = "3")?.id)

    /** As the room's stage does: a sound from a microphone that is off is not speech. */
    @Test fun ignoresAMutedMicrophone() = assertNull(talking(view, state("2", mics = setOf("1")), null))

    @Test fun ignoresSomeoneWhoLeftTheStage() = assertNull(talking(view, state("9", mics = setOf("9")), showing = "9"))
}

package ng.heynaija.app.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ng.heynaija.app.api.PostImage

class LayersTest {
    private val picture = PostImage("uploads/a", "", 1200, 800)

    @Test
    fun picturesVideosAndSigningInOpenOverThePageTheRestReplaceIt() {
        assertTrue(Route.Images(listOf(picture), 0).layer)
        assertTrue(Route.Video("https://media.example/v.m3u8").layer)
        assertTrue(Route.SignIn.layer)
        assertTrue(Route.SignUp().layer)
        assertFalse(Route.Thread("p").layer)
        assertFalse(Route.Compose().layer)
        assertFalse(Route.Report("postId" to "p", "post").layer)
        assertTrue(Route.SignIn.signingIn)
        assertTrue(Route.SignUp("HN-1").signingIn)
        assertFalse(Route.Images(listOf(picture), 0).signingIn)
    }

    @Test
    fun aPictureOpensOverTheFeedWhichStaysThePage() {
        val navigator = Navigator()
        val home = navigator.page
        navigator.push(Route.Images(listOf(picture), 0))
        assertEquals(home, navigator.page)
        assertEquals(listOf<Route>(Route.Images(listOf(picture), 0)), navigator.layers.map { it.route })
        navigator.pop()
        assertEquals(home, navigator.page)
        assertTrue(navigator.layers.isEmpty())
    }

    @Test
    fun joiningTakesSignInsPlaceInTheSameSheet() {
        val navigator = Navigator()
        navigator.push(Route.Profile("ada"))
        val profile = navigator.page
        navigator.push(Route.SignIn)
        navigator.replace(Route.SignUp())
        assertEquals(profile, navigator.page)
        assertEquals(listOf<Route>(Route.SignUp()), navigator.layers.map { it.route })
    }

    @Test
    fun aScreenOpenedFromTheSheetCoversItUntilItCloses() {
        // A debug build's "Server" line opens Settings from the sign-in form.
        val navigator = Navigator()
        navigator.push(Route.SignIn)
        navigator.push(Route.Settings)
        assertEquals(Route.Settings, navigator.page.route)
        assertTrue(navigator.layers.isEmpty())
        navigator.pop()
        assertEquals(Route.Home, navigator.page.route)
        assertEquals(listOf<Route>(Route.SignIn), navigator.layers.map { it.route })
    }

    @Test
    fun signingInLeavesNoSheetBehind() {
        val navigator = Navigator()
        navigator.push(Route.SignIn)
        navigator.reset()
        assertEquals(Route.Home, navigator.page.route)
        assertTrue(navigator.layers.isEmpty())
    }
}

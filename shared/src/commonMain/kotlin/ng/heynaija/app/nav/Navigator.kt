package ng.heynaija.app.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import ng.heynaija.app.api.CommunityRef
import ng.heynaija.app.api.FollowList
import ng.heynaija.app.api.PeopleList
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.StoryDraft
import ng.heynaija.app.api.PostImage
import ng.heynaija.app.api.SchoolEntry
import ng.heynaija.app.media.MediaOrigin
import ng.heynaija.app.media.VideoLend

/** A screen, with what it needs to open. */
sealed interface Route {
    data object Home : Route
    data object Search : Route
    data object Communities : Route
    data object Notifications : Route
    /** The member's own profile, or a prompt to sign in. */
    data object Me : Route

    /**
     * A post and its conversation; [post] shows at once while the rest loads. With
     * [gist], a reply in that Gist and the replies under it.
     */
    data class Thread(val id: String, val post: Post? = null, val gist: String? = null) : Route
    data class Profile(val handle: String) : Route
    /**
     * The people on a profile (ADR 0046 in the web repository), open on [list]'s tab.
     * [name] is the member's own, for the bar: a link has none, and shows the handle.
     */
    data class Follows(val handle: String, val list: FollowList = FollowList.Followers, val name: String? = null) : Route
    data class Community(val slug: String) : Route
    data class Hashtag(val tag: String) : Route
    data object Bookmarks : Route
    data object Settings : Route
    data object EditProfile : Route
    data object NotificationSettings : Route
    /** Posts marked sensitive (ADR 0020): adults only. */
    data object SensitiveSettings : Route
    data object DeleteAccount : Route
    /** A live audio room: who is on stage, joining and speaking, and its replies. */
    data class Gist(val id: String) : Route

    // Games (ADR 0028 in the web repository), for members the `games` flag is on for.
    /** The member's Game Score and the games. */
    data object Games : Route
    /** A leaderboard: [board] is 'score', 'chess' or 'keno'. */
    data class GamesLeaderboard(val board: String = "score") : Route
    /** How games scoring works. */
    data object GamesScoring : Route
    /**
     * Chess, on one of its tabs ('play', 'leaderboard', 'competitions', 'posts'):
     * [opponent] starts a challenge to that handle.
     */
    data class Chess(val opponent: String? = null, val tab: String = "play") : Route
    /** Every competition the app can show. */
    data object Competitions : Route
    /** One competition: its rules, standings, and entering. */
    data class Competition(val id: String) : Route
    /** A community's Lichess team and its tournaments. */
    data class ChessTeam(val slug: String) : Route
    /** One chess game, to follow or play. */
    data class ChessGame(val id: String) : Route
    /** Trivia, on one of its tabs ('play', 'leaderboard', 'competitions', 'posts'). */
    data class Trivia(val tab: String = "play") : Route
    /** One Trivia round, to play or follow. */
    data class TriviaRound(val id: String) : Route

    // Find your set (ADR 0050 and 0051 in the web repository), for members the `findYourSet` flag is on for.
    /** The member's schools, and the search by place, year and name. */
    data object Schools : Route
    /** Adding a school that is not on the list yet, filled in with what was searched for. */
    data class AddSchool(val prefill: SchoolPrefill = SchoolPrefill()) : Route
    /**
     * A school's page. [year]: the year searched for, which "Were you here?" starts
     * from. [added]: the member has just added it, and the page says so. [typed]: their
     * years and who can find them, as typed on Add a school, which that form starts from.
     */
    data class School(val slug: String, val year: Int? = null, val added: Boolean = false, val typed: SchoolEntry? = null) : Route
    /**
     * The member's years at one of their schools, who can find them there, how people there
     * knew them, and Remove. [known]: opened to add the name they went by.
     */
    data class SchoolYears(val slug: String, val known: Boolean = false) : Route
    /** One list of people at one of the member's schools, a page at a time. */
    data class SchoolPeople(val slug: String, val list: PeopleList) : Route
    /** A school's History (ADR 0052): every change to it, newest first, with Yes, No and Undo. */
    data class SchoolHistory(val slug: String) : Route
    /** Suggest a change to a school's names, places or details. */
    data class SuggestSchoolChange(val slug: String) : Route
    /** Same school as another?: find the other school and suggest merging the two. [q]: a search to start with. */
    data class SameSchool(val slug: String, val q: String? = null) : Route
    /** Report this school, to site moderators. */
    data class ReportSchool(val slug: String) : Route

    // Circles (ADR 0053 in the web repository): a private place for each set and each whole school.
    /** The member's circles, and the ones they left. */
    data object Circles : Route
    /** A circle's posts, with its post box, Show in my Following feed and Leave this circle. */
    data class Circle(val id: String) : Route
    /** The people in a circle. */
    data class CirclePeople(val id: String) : Route

    /** What a post says now and what it said before each edit (web ADR 0059). */
    data class EditHistory(val id: String) : Route

    // Full screen, without the tab bar.
    /** A new post, reply or quote; with [gist], a reply in that Gist (to [replyTo], or to the Gist itself). */
    /** [story]: an update to that story. [draft]: what was already written for it, elsewhere. */
    /** [circle]: a new post in that circle (ADR 0053 in the web repository), from the circle's own screen. */
    /** [edit]: the member's own post, to change its words (web ADR 0059). */
    data class Compose(
        val replyTo: Post? = null,
        val quote: Post? = null,
        val community: CommunityRef? = null,
        val circle: ng.heynaija.app.api.Circle? = null,
        val gist: String? = null,
        val story: StoryDraft? = null,
        val draft: ComposeDraft? = null,
        val edit: Post? = null,
    ) : Route
    /** [origins]: where each picture sits in the post it was opened from, to grow from and shrink back into. */
    data class Images(val images: List<PostImage>, val start: Int, val origins: List<MediaOrigin>? = null) : Route
    /**
     * A post's clip, full screen. [origin]: where it sits in the post, to grow from and
     * shrink back into. [lend]: the post's own player, which plays on here.
     */
    data class Video(val url: String, val startMs: Long = 0, val origin: MediaOrigin? = null, val lend: VideoLend? = null) : Route
    /** [target] is `"postId" to id` or `"handle" to handle`. */
    data class Report(val target: Pair<String, String>, val what: String) : Route
    /** Report a safety concern, from Settings: about no one post or account. */
    data object ReportConcern : Route
    data object SignIn : Route
    /** Joining; [invite] is the code from an invite link (`/join?code=…`), filled in. */
    data class SignUp(val invite: String = "") : Route

    /** The sign-in or join form, which share one sheet. */
    val signingIn: Boolean
        get() = this == SignIn || this is SignUp

    /**
     * Drawn over the screen that opened it, which stays where it was, tab bar and all
     * (App.kt): a picture or video grows from its post, and signing in rises as a sheet.
     */
    val layer: Boolean
        get() = this is Images || this is Video || signingIn

    val fullScreen: Boolean
        get() = this is Compose || this is Images || this is Video || this is Report || this is ReportConcern || this is ReportSchool || this is SignIn || this is SignUp

    /**
     * Screens that ask a visitor to sign in, and open again once they have: a Gist, or a
     * reply in one (GistSignIn), as on the web, and Report a safety concern.
     */
    val opensAgainAfterSignIn: Boolean
        get() = this is Gist || (this is Thread && gist != null) || this is ReportConcern
}

enum class Motion { Push, Pop, Tab }

enum class Tab(val root: Route) {
    Home(Route.Home),
    Search(Route.Search),
    Communities(Route.Communities),
    Notifications(Route.Notifications),
    Me(Route.Me),
}

/**
 * Words written in a smaller box before the full composer took over (the Gist page's
 * reply box, whose Link button opens it): [start]..[end] was selected there, and the
 * Link panel opens over it, with those words ready to carry the link.
 */
data class ComposeDraft(val text: String, val start: Int, val end: Int)

/** What the Add a school form starts with: the place and name searched for (`/schools/new?…`). */
data class SchoolPrefill(
    val country: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val town: String? = null,
    val name: String? = null,
)

/** A route on a stack, with the view models its screen made; they go when it is popped. */
class Entry(val route: Route) : ViewModelStoreOwner {
    val id = next++
    override val viewModelStore = ViewModelStore()

    private companion object {
        var next = 0L
    }
}

/**
 * A back stack per tab, like the apps people know: switching tabs keeps each
 * one where it was, and pressing the current tab again goes back to its top.
 */
class Navigator {
    var tab by mutableStateOf(Tab.Home)
        private set

    private val stacks: Map<Tab, SnapshotStateList<Entry>> = Tab.entries.associateWith { mutableStateListOf(Entry(it.root)) }

    val stack: List<Entry> get() = stacks.getValue(tab)
    val top: Entry get() = stack.last()

    /** The screen under any layers ([Route.layer]): what slides when screens change. */
    val page: Entry get() = stack.last { !it.route.layer }

    /**
     * The layers over [page], lowest first. A screen opened from a layer (Settings, from
     * the sign-in sheet) covers it, and it shows again when that screen closes.
     */
    val layers: List<Entry> get() = stack.takeLastWhile { it.route.layer }

    /** How the last change moved, so the screen change can slide or fade to match. */
    var motion by mutableStateOf(Motion.Tab)
        private set

    /** Bumped when the current tab is pressed at its root: its list scrolls to the top. */
    var reselected by mutableIntStateOf(0)
        private set

    val canPop: Boolean get() = stack.size > 1 || tab != Tab.Home

    private val signingIn: Boolean get() = top.route.signingIn

    /** With the sign-in or sign-up form on top, the screen it was opened from. */
    val beforeSignIn: Route?
        get() = stack.takeIf { it.size > 1 && signingIn }?.let { it[it.lastIndex - 1].route }

    /**
     * The link that asked to sign in first ([signInFirst]), while the form is open:
     * it opens once the person has signed in. Closing the form forgets it.
     */
    var afterSignIn: String? by mutableStateOf(null)
        private set

    /** The sign-in form, over whatever is open; [link] opens after signing in. */
    fun signInFirst(link: String) {
        if (!signingIn) push(Route.SignIn)
        afterSignIn = link
    }

    fun push(route: Route) {
        motion = Motion.Push
        stacks.getValue(tab).add(Entry(route))
    }

    /** Replaces the screen on top, as signing in replaces its form with the app. */
    fun replace(route: Route) {
        val stack = stacks.getValue(tab)
        stack.removeAt(stack.lastIndex).viewModelStore.clear()
        motion = Motion.Push
        stack.add(Entry(route))
    }

    fun pop(): Boolean {
        val stack = stacks.getValue(tab)
        if (signingIn) afterSignIn = null
        if (stack.size > 1) {
            motion = Motion.Pop
            stack.removeAt(stack.lastIndex).viewModelStore.clear()
            return true
        }
        if (tab != Tab.Home) {
            motion = Motion.Tab
            tab = Tab.Home
            return true
        }
        return false
    }

    /**
     * Opens [route] from outside the app, from a tapped notification: a tab's own
     * screen as that tab, anything else over the Notifications tab, so that Back
     * leads to the list it came from.
     */
    fun openFromNotification(route: Route) {
        val root = Tab.entries.firstOrNull { it.root == route }
        val target = root ?: Tab.Notifications
        if (target != tab) {
            motion = Motion.Tab
            tab = target
        }
        if (root == null) push(route)
    }

    /**
     * Opens [route] from a link to the site: a tab's own screen as that tab,
     * anything else over whatever is open, as a link tapped inside the app would.
     * Back returns there. The screen already on top is not opened twice.
     */
    fun openFromLink(route: Route) {
        val root = Tab.entries.firstOrNull { it.root == route }
        if (root != null) {
            if (root != tab) {
                motion = Motion.Tab
                tab = root
            }
            val stack = stacks.getValue(tab)
            if (stack.size > 1) {
                motion = Motion.Pop
                while (stack.size > 1) stack.removeAt(stack.lastIndex).viewModelStore.clear()
            }
            return
        }
        if (top.route != route) push(route)
    }

    /**
     * Back to [route] where this tab already has it open, with everything above it
     * closed; opened on top otherwise. For the bar that leads back to the Gist the
     * member is in, so that going back and forth does not stack up copies of it.
     */
    fun returnTo(route: Route) {
        val stack = stacks.getValue(tab)
        val at = stack.indexOfLast { it.route == route }
        if (at < 0) return push(route)
        if (at == stack.lastIndex) return
        motion = Motion.Pop
        while (stack.lastIndex > at) stack.removeAt(stack.lastIndex).viewModelStore.clear()
    }

    /**
     * Closes the screens right under the one on top that [done] names, so that Back passes
     * them: the Add a school form, once the member added one of the schools it offered.
     */
    fun closeUnder(done: (Route) -> Boolean) {
        val stack = stacks.getValue(tab)
        while (stack.size > 2 && done(stack[stack.lastIndex - 1].route)) stack.removeAt(stack.lastIndex - 1).viewModelStore.clear()
    }

    fun select(target: Tab) {
        if (target == tab) {
            val stack = stacks.getValue(tab)
            if (stack.size > 1) {
                motion = Motion.Pop
                while (stack.size > 1) stack.removeAt(stack.lastIndex).viewModelStore.clear()
            } else {
                reselected++
            }
            return
        }
        motion = Motion.Tab
        tab = target
    }

    /** Every tab back at its root: after signing in or out. */
    fun reset() {
        afterSignIn = null
        for ((t, stack) in stacks) {
            stack.forEach { it.viewModelStore.clear() }
            stack.clear()
            stack.add(Entry(t.root))
        }
        tab = Tab.Home
        motion = Motion.Tab
    }
}

package ng.heynaija.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.IdToken
import ng.heynaija.app.api.KratosAuth
import ng.heynaija.app.api.Me
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.Server
import ng.heynaija.app.api.Servers
import ng.heynaija.app.games.chess.LichessReturn
import ng.heynaija.app.games.chess.chessNotice
import ng.heynaija.app.games.chess.lichessAnswer
import ng.heynaija.app.gists.GistRoom
import ng.heynaija.app.gists.GistRooms
import ng.heynaija.app.media.GifClient
import ng.heynaija.app.media.VideoPlace
import ng.heynaija.app.nav.LinkTarget
import ng.heynaija.app.nav.Navigator
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.gamesLink
import ng.heynaija.app.nav.linkTarget
import ng.heynaija.app.nav.needsAccount
import ng.heynaija.app.nav.schoolsLink
import ng.heynaija.app.nav.sitePath
import ng.heynaija.app.platform.AgeSignals
import ng.heynaija.app.platform.KeyValueStore
import ng.heynaija.app.platform.Platform
import ng.heynaija.app.platform.PushDevice
import ng.heynaija.app.platform.PushEvents
import ng.heynaija.app.platform.StoreAge
import ng.heynaija.app.platform.storeAgeRefusal
import ng.heynaija.app.schools.FIND_YOUR_SET_NOT_OPEN
import ng.heynaija.app.schools.SchoolChanges
import ng.heynaija.app.theme.ThemeSetting
import ng.heynaija.app.ui.ShownInFull
import ng.heynaija.app.ui.storyDraft

/** Who is using the app. [Unknown] only while the app starts. */
sealed interface Account {
    data object Unknown : Account
    data object SignedOut : Account
    data class SignedIn(val me: Me) : Account
}

/** A change to a post that every list showing it should take up. */
sealed interface PostChange {
    data class Updated(val post: Post) : PostChange
    /** The member changed the words of their post: [post] is what the API answered. */
    data class Edited(val post: Post) : PostChange
    data class Deleted(val id: String) : PostChange
    /** The member posted: feeds that would show it start again from the top. [replyTo]: the post it answers. */
    data class Created(val id: String, val replyTo: String? = null) : PostChange
    /** A member changed their name or photo: their posts on every screen show the new ones. */
    data class Author(val id: String, val handle: String, val name: String?, val avatar: String?) : PostChange
    /** The member blocked or muted [handle]: that member's posts leave every list now, as the server leaves them out from here on. */
    data class Hidden(val handle: String) : PostChange
}

/** Whether this post is one [change] takes away: written or reposted by the member just blocked or muted. */
fun Post.hiddenBy(change: PostChange.Hidden): Boolean =
    authorHandle.equals(change.handle, ignoreCase = true) || repostedBy?.handle.equals(change.handle, ignoreCase = true)

/**
 * This post after [change]: the post itself takes the new words and what was found in
 * them, and keeps why it is in this list; a post that quotes it shows the new words too.
 */
fun Post.withEdit(change: PostChange.Edited): Post {
    val to = change.post
    if (id == to.id) {
        return copy(
            text = to.text,
            mentions = to.mentions,
            hashtags = to.hashtags,
            links = to.links,
            linkPreview = to.linkPreview,
            editedAt = to.editedAt,
            viewerEdit = to.viewerEdit,
        )
    }
    val quoted = quote?.takeIf { it.id == to.id && !it.unavailable } ?: return this
    return copy(quote = quoted.copy(text = to.text, editedAt = to.editedAt))
}

/** Whether the member can still change this post's words at [now], by its time and the edits left (web ADR 0059). */
fun Post.editableAt(now: Instant): Boolean {
    val edit = viewerEdit ?: return false
    val until = runCatching { Instant.parse(edit.until) }.getOrNull() ?: return false
    return edit.left > 0 && now < until
}

/** This post with [change]'s name and photo wherever its author appears on it. */
fun Post.withAuthor(change: PostChange.Author): Post {
    val mine = authorId == change.id
    return copy(
        authorName = if (mine) change.name else authorName,
        authorAvatar = if (mine) change.avatar else authorAvatar,
        quote = quote?.let { if (it.authorHandle == change.handle) it.copy(authorName = change.name, authorAvatar = change.avatar) else it },
        replyTo = replyTo?.let { if (it.authorHandle == change.handle) it.copy(authorName = change.name, authorAvatar = change.avatar) else it },
        repostedBy = repostedBy?.let { if (it.id == change.id) it.copy(displayName = change.name) else it },
    )
}

private const val TOKEN = "session_token"
private const val ME = "me"
private const val SERVER = "server"
// The push token the server was last given, and whether the member turned push off here.
private const val PUSH_TOKEN = "push_token"
private const val PUSH_OFF = "push_off"
private const val PUSH_OFFER_DISMISSED = "push_offer_dismissed"

/**
 * Push on this phone: whether the server and this build can push to it at all
 * ([available]), whether they do now ([on]), and whether the member turned it off
 * in Settings ([off]).
 */
data class PushState(val available: Boolean = false, val on: Boolean = false, val off: Boolean = false, val offerDismissed: Boolean = false)

/**
 * Who the app is signed in as, from what it keeps: for code that runs without the
 * app open, such as showing a push notification. Null when signed out.
 */
fun savedMemberId(secure: KeyValueStore, settings: KeyValueStore): String? {
    if (secure.get(TOKEN) == null) return null
    val me = settings.get(ME) ?: return null
    return runCatching { HeyNaijaApi.json.decodeFromString(Me.serializer(), me).id }.getOrNull()
}

/**
 * The app's one state holder: the session, the API, navigation, and the events
 * screens share. Screens reach it through [LocalApp].
 */
class AppState(val platform: Platform) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    init {
        Servers.current = if (platform.debug) Server.byKey(platform.settings.get(SERVER)) else Server.Production
    }

    private var token: String? = platform.secure.get(TOKEN)

    val api = HeyNaijaApi(token = { token }, onSignedOut = { scope.launch { forget() } })
    val gifs = GifClient(askKeys = { api.gifSettings().keys })
    val kratos = KratosAuth()
    val navigator = Navigator()
    /** Light, dark or as the phone is: kept on this phone (Settings). */
    val theme = ThemeSetting(platform.settings)

    private val _account = MutableStateFlow<Account>(Account.Unknown)
    val account: StateFlow<Account> = _account.asStateFlow()

    val me: Me? get() = (account.value as? Account.SignedIn)?.me

    private val _changes = MutableSharedFlow<PostChange>(extraBufferCapacity = 16)
    val changes: SharedFlow<PostChange> = _changes.asSharedFlow()

    private val _push = MutableStateFlow(
        PushState(off = platform.settings.get(PUSH_OFF) != null, offerDismissed = platform.settings.get(PUSH_OFFER_DISMISSED) != null),
    )
    val push: StateFlow<PushState> = _push.asStateFlow()

    init {
        scope.launch { PushEvents.newToken.collect { syncPush() } }
        scope.launch { PushEvents.arrived.collect { refreshMe() } }
    }

    private val _playing = MutableStateFlow<String?>(null)
    /** The post whose video is playing in a list: one at a time, as on the web. */
    val playingVideo: StateFlow<String?> = _playing.asStateFlow()

    fun playVideo(postId: String) {
        _playing.value = postId
    }

    /** A school added, changed or removed: Find your set and Settings list the member's schools again. */
    val schoolChanges = SchoolChanges()

    /** The long posts opened in place with Show more: whole wherever they show, for the session. */
    val shownInFull = ShownInFull()

    private val videoPlaces = mutableStateMapOf<String, VideoPlace>()

    /** Where the video at [url] (its playlist) got to, if it has been played. */
    fun videoPlace(url: String): VideoPlace? = videoPlaces[url]

    /** Keeps where a video got to; null forgets it, as when it played to the end. */
    fun keepVideoPlace(url: String, place: VideoPlace?) {
        if (place == null) videoPlaces.remove(url) else videoPlaces[url] = place
    }

    /** The place of a video that was playing when its screen was left, once: the first player for it to ask carries on. */
    fun takeVideoToCarryOn(url: String): VideoPlace? {
        val place = videoPlaces[url]?.takeIf { it.carryOn } ?: return null
        videoPlaces[url] = place.copy(carryOn = false)
        return place
    }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Short notes for the snackbar: "Posted", or why something did not work. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun say(message: String) {
        _messages.tryEmit(message)
    }

    fun emit(change: PostChange) {
        _changes.tryEmit(change)
    }

    /** The Gists that are open, and the one the member is in: it plays on over the rest of the app. */
    val gists = GistRooms(platform.gistKeeper, scope) { id, onPresence, foreground ->
        GistRoom(id, api, platform.gistAudio, changes, ::say, scope, platform.debug, onPresence, foreground)
    }

    /** Reads the saved session: shown at once from the last copy of `/v1/me`, then checked. */
    fun start() {
        val saved = token
        if (platform.debug) println("HeyNaija: starting ${if (saved == null) "signed out" else "with a saved session"} on ${Servers.current.label}")
        if (saved == null) {
            _account.value = Account.SignedOut
            return
        }
        val cached = platform.settings.get(ME)?.let { runCatching { HeyNaijaApi.json.decodeFromString(Me.serializer(), it) }.getOrNull() }
        _account.value = cached?.let { Account.SignedIn(it) } ?: Account.Unknown
        scope.launch {
            refreshMe(firstLoad = cached == null)
            syncPush()
        }
    }

    // How many times `/v1/me` was asked, so that an answer overtaken by a later ask is
    // dropped: one sent before notifications were marked read would bring the old count back.
    private var meAsked = 0

    /** Asks `/v1/me` again: for the unread count, a changed profile, or a finished welcome. */
    suspend fun refreshMe(firstLoad: Boolean = false) {
        if (token == null) return
        val ask = ++meAsked
        try {
            val me = api.me()
            if (ask != meAsked && this.me != null) return
            platform.settings.set(ME, HeyNaijaApi.json.encodeToString(Me.serializer(), me))
            show(me)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (platform.debug) println("HeyNaija: /v1/me answered ${e.status} ${e.code}")
            // 401 has already signed out (onSignedOut). A 403 is an account that joined without
            // an invite while joining needed one, or a suspended account: neither can use the app.
            if (e.status == 403) forget()
            else if (firstLoad) _account.value = Account.SignedOut
        } catch (e: Exception) {
            // Offline at launch with nothing cached: show the app signed out until it can ask.
            if (firstLoad) _account.value = Account.SignedOut
        }
    }

    fun updateMe(change: (Me) -> Me) {
        show(change(me ?: return))
    }

    /** Signs [me] in, and puts a new name or photo on their posts already on screen. */
    private fun show(me: Me) {
        val before = this.me
        _account.value = Account.SignedIn(me)
        if (before != null && before.id == me.id && (before.displayName != me.displayName || before.avatar != me.avatar)) {
            emit(PostChange.Author(me.id, before.handle, me.displayName, me.avatar))
        }
    }

    // What the app store said about the person's age while the app is open, once it let them in.
    private var storeAge: StoreAge? = null

    /**
     * Whether the app store's age check lets this person sign in or join: null when
     * it does, or what to tell them. Asked before either, where the store has a check
     * ([signals]); an answer that lets them in is kept while the app is open, so the
     * store asks once.
     */
    suspend fun ageRefusal(signals: AgeSignals?): String? {
        if (signals == null || storeAge != null) return null
        val age = signals.check()
        if (age == StoreAge.Adult || age == StoreAge.Unchecked) storeAge = age
        return storeAgeRefusal(age, signals.store)
    }

    /**
     * Keeps a new session's token and loads the member. [via] is the Google or
     * Apple sign-in it came from: Apple's one-time code goes to the server, which
     * keeps a token to revoke when the account is erased (ADR 0026 in the web
     * repository). If that fails, the next Apple sign-in sends another.
     */
    suspend fun signedIn(newToken: String, via: IdToken? = null) {
        // The screen that asked to sign in first opens again (a Gist, or Report a safety concern).
        val back = navigator.beforeSignIn?.takeIf { it.opensAgainAfterSignIn }
        // A link that needed an account (openLink) goes on to its page instead.
        val link = navigator.afterSignIn
        token = newToken
        platform.secure.set(TOKEN, newToken)
        refreshMe(firstLoad = true)
        navigator.reset()
        if (link != null && me != null) openLink(link) else back?.let(navigator::openFromLink)
        via?.appleCode?.let { code ->
            scope.launch {
                try {
                    api.keepAppleToken(code)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (platform.debug) println("HeyNaija: the server did not keep Apple's code: ${e.message}")
                }
            }
        }
        syncPush()
    }

    /** Ends the session here and in Kratos. */
    suspend fun signOut() {
        val ending = token ?: return
        // Out of any Gist while the session can still tell the API.
        gists.leave()
        platform.push?.let { stopPush(it) }
        runCatching { api.logout() }
        kratos.logout(ending)
        forget()
    }

    private fun forget() {
        // The session ended some other way (the API said so): still out of any Gist here.
        gists.leave()
        token = null
        platform.secure.set(TOKEN, null)
        platform.settings.set(ME, null)
        _account.value = Account.SignedOut
        navigator.reset()
        // Whatever the server still sends to this phone is refused from now on, and
        // the next member's notifications are sealed with a new key.
        platform.push?.let { push ->
            scope.launch { push.deleteToken() }
            push.forgetKey()
        }
        platform.settings.set(PUSH_TOKEN, null)
        platform.settings.set(PUSH_OFF, null)
        _push.value = PushState(offerDismissed = _push.value.offerDismissed)
    }

    /**
     * Push to this phone (ADR 0023 in the web repository). Run when the app starts
     * signed in, after signing in, when the push service changes the token, and
     * when the member turns push on or off: the server gets this installation's
     * current token for the member signed in or, when notifications may not show
     * here or the member turned them off, loses it, so that email carries them.
     */
    suspend fun syncPush() {
        val push = platform.push ?: return
        if (token == null) return
        val available = try {
            push.service in api.pushServices()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        val off = platform.settings.get(PUSH_OFF) != null
        _push.update { it.copy(available = available, off = off) }
        if (!available) return
        if (off || !push.allowed()) {
            stopPush(push)
            _push.update { it.copy(on = false) }
            return
        }
        val device = push.token() ?: return
        try {
            api.registerPushDevice(push.service, device, push.key())
            platform.settings.set(PUSH_TOKEN, device)
            _push.update { it.copy(on = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (platform.debug) println("HeyNaija: push registration failed: ${e.message}")
        }
    }

    /** The app came back to the front: notifications may have been allowed or blocked in the system's settings. */
    fun pushMayHaveChanged() {
        val push = platform.push ?: return
        val state = _push.value
        if (!state.available || state.off) return
        scope.launch { if (push.allowed() != state.on) syncPush() }
    }

    /** The member turned push on or off in Settings, or on from the offer in Notifications. */
    suspend fun setPushOff(off: Boolean) {
        platform.settings.set(PUSH_OFF, if (off) "1" else null)
        syncPush()
    }

    fun dismissPushOffer() {
        platform.settings.set(PUSH_OFFER_DISMISSED, "1")
        _push.update { it.copy(offerDismissed = true) }
    }

    /** Takes this phone's push back from the server, while the session still works. */
    private suspend fun stopPush(push: PushDevice) {
        val registered = platform.settings.get(PUSH_TOKEN) ?: return
        try {
            api.removePushDevice(push.service, registered)
            platform.settings.set(PUSH_TOKEN, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Tried again next time; the server keeps pushing until then.
        }
    }

    /**
     * Every link to the site, wherever it was tapped: one the system opened the app
     * with ([WebLinks]: from WhatsApp, Messages or an email), a notification, a link
     * in a post or its preview, a page from Settings. One rule for all of them
     * (docs/deployment/app-links.md in the web repository):
     *
     * 1. The app has a screen for the page: the screen opens.
     * 2. Signed out, and the page needs an account: sign in first, then the page opens.
     * 3. Signed in, but the page is not open to them (Games, Find your set): a message says why.
     * 4. The app has no screen for the page yet: the browser opens it.
     * 5. The page stays on the website (signing in, unsubscribing, downloads): the browser opens it.
     *
     * With [fromNotification], a screen opens over the Notifications tab, where the
     * notification would have been seen. A link to another site is not one of these.
     */
    fun openLink(link: String, fromNotification: Boolean = false) {
        val web = Servers.current.web
        val path = sitePath(link, web, orSite = platform.debug) ?: return
        when (val target = linkTarget(path)) {
            is LinkTarget.Screen -> open(target.route, link, fromNotification)
            is LinkTarget.Search -> {
                _searchWords.value = target.words
                open(Route.Search, link, fromNotification)
            }
            is LinkTarget.Quote -> quote(target.postId, link)
            is LinkTarget.LichessAnswer -> LichessReturn.deliver(target.answer)
            LinkTarget.Browser -> openInBrowser("$web$path")
        }
    }

    /** Whether [link] is to this site: [openLink] decides what it does. */
    fun isSiteLink(link: String): Boolean = sitePath(link, Servers.current.web, orSite = platform.debug) != null

    /** Opens [url] in the phone's browser, never in the app: a page the app has no screen for. */
    fun openInBrowser(url: String) {
        if (platform.browser?.open(url) != true) say("There is no web browser on this phone to open that page.")
    }

    private fun open(route: Route, link: String, fromNotification: Boolean) {
        val me = me
        when {
            me == null && route.needsAccount -> navigator.signInFirst(link)
            route.gamesLink && me?.has("games") != true -> say(GAMES_NOT_OPEN)
            // Find your set: only while its flag is on for them, and never for anyone under 18 (/v1/me turns it off for them).
            route.schoolsLink && me?.has("findYourSet") != true -> say(FIND_YOUR_SET_NOT_OPEN)
            route is Route.SignUp && me != null -> say("You are signed in already.")
            fromNotification -> navigator.openFromNotification(route)
            else -> navigator.openFromLink(route)
        }
    }

    /** A link to quote a post (`/p/:id/quote`): the post loads, then the quote opens to be written. */
    private fun quote(postId: String, link: String) {
        if (me == null) return navigator.signInFirst(link)
        scope.launch {
            val post = try {
                api.post(postId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (post == null || post.unavailable) say("That post cannot be quoted. It may have been removed.")
            // A circle's post stays in its circle (ADR 0053 in the web repository).
            else if (post.circle != null) say("A post in a circle can’t be quoted, and can’t quote another post.")
            else navigator.openFromLink(Route.Compose(quote = post))
        }
    }

    private val _searchWords = MutableStateFlow<String?>(null)
    /** The words from a search link (`/search?q=…`), until the Search screen has taken them. */
    val searchWords: StateFlow<String?> = _searchWords.asStateFlow()

    fun searchWordsTaken(words: String) {
        _searchWords.compareAndSet(words, null)
    }

    // Games: connecting Lichess comes back to the app (LichessReturn), from the browser or iOS's sign-in sheet.

    private val _chessChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Something on the chess screen changed elsewhere: Lichess was connected. */
    val chessChanged: SharedFlow<Unit> = _chessChanged.asSharedFlow()

    /**
     * What Lichess sent back after the member said yes or no to connecting their
     * account: finishes the link with the API and says how it went.
     */
    suspend fun finishLichessLink(link: String) {
        val answer = lichessAnswer(link) ?: return
        val failure = when {
            answer.error == "access_denied" -> "Lichess was not connected: you said no on Lichess."
            answer.code == null || answer.state == null -> "That link to Lichess ran out or was not yours. Start again."
            else -> try {
                api.completeLichessLink(answer.code, answer.state)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                chessNotice(e.code) ?: "Lichess could not be connected. Try again in a moment."
            } catch (e: Exception) {
                "Lichess could not be connected. Check your connection and try again."
            }
        }
        say(failure ?: "Your Lichess account is connected.")
        _chessChanged.tryEmit(Unit)
    }

    val currentToken: String? get() = token

    fun switchServer(server: Server) {
        if (server == Servers.current) return
        scope.launch {
            signOut()
            Servers.current = server
            platform.settings.set(SERVER, server.key)
            forget()
            gifs.forget()
            gifs.refreshKeys()
        }
    }

    /** The reply being written in a sheet over the current page, if any. */
    var replying by mutableStateOf<Route.Compose?>(null)

    /** Replies to [post] (in Gist [gist]) in a sheet over this page, without leaving it. */
    fun reply(post: Post, gist: String? = null) = requireMember { replying = Route.Compose(replyTo = post, gist = gist) }

    /**
     * The next update to the story [post] starts or belongs to (web ADR 0024), in the
     * same sheet, over the story's own screen so it lands where it was written.
     */
    fun addUpdate(post: Post) = requireMember {
        val story = post.storyDraft()
        if ((navigator.stack.lastOrNull()?.route as? Route.Thread)?.id != story.id) navigator.push(Route.Thread(story.id))
        replying = Route.Compose(story = story)
    }

    /**
     * The app was opened afresh over a state that was already running (Android: its
     * activity had finished, the process had not): every tab at its top and no reply
     * half-open, as the app has always opened. The Gist the member is in is not a
     * screen, so it stays, with its bar.
     */
    fun freshStart() {
        navigator.reset()
        replying = null
    }

    /** Runs [block] for a member, or sends a visitor to sign in. */
    fun requireMember(block: (Me) -> Unit) {
        val me = me
        if (me != null) block(me) else navigator.push(Route.SignIn)
    }

    /**
     * Changes a post at once on every screen ([optimistic]), then asks the API; if
     * that fails, puts it back and says why.
     */
    fun act(before: Post, optimistic: Post, failure: String, call: suspend () -> Unit) {
        emit(PostChange.Updated(optimistic))
        scope.launch {
            try {
                call()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(PostChange.Updated(before))
                say((e as? ApiException)?.message?.takeIf { e.code != null } ?: failure)
            }
        }
    }

    /** A reply in a Gist ([gist]) is liked through the Gist. */
    fun toggleLike(post: Post, gist: String? = null) = requireMember {
        val on = !post.viewerLiked
        act(post, post.copy(viewerLiked = on, likeCount = (post.likeCount + if (on) 1 else -1).coerceAtLeast(0)), "That like did not go through.") {
            if (gist != null) api.setGistReplyLike(gist, post.id, on) else api.setLike(post.id, on)
        }
    }

    /** The Gist's host hides a reply from everyone, or shows it again. */
    fun hideGistReply(gist: String, post: Post, hidden: Boolean) {
        scope.launch {
            try {
                api.hideGistReply(gist, post.id, hidden)
                // Shown again: the stub in hand has no text, so read the reply afresh.
                emit(PostChange.Updated(if (hidden) post.copy(unavailable = true, hiddenByHost = true) else api.gistReply(gist, post.id)))
                say(if (hidden) "Reply hidden" else "Reply shown")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say((e as? ApiException)?.message?.takeIf { e.code != null } ?: "That did not work. Try again.")
            }
        }
    }

    fun toggleRepost(post: Post) = requireMember {
        val on = !post.viewerReposted
        act(post, post.copy(viewerReposted = on, repostCount = (post.repostCount + if (on) 1 else -1).coerceAtLeast(0)), "That repost did not go through.") {
            api.setRepost(post.id, on)
        }
        if (on) say("Reposted")
    }

    fun toggleBookmark(post: Post) = requireMember {
        val on = !post.viewerBookmarked
        act(post, post.copy(viewerBookmarked = on), "That bookmark did not save.") { api.setBookmark(post.id, on) }
        say(if (on) "Saved to your bookmarks" else "Removed from your bookmarks")
    }

    fun delete(post: Post) {
        scope.launch {
            try {
                api.deletePost(post.id)
                emit(PostChange.Deleted(post.id))
                say("Post deleted")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("The post could not be deleted. Try again.")
            }
        }
    }

    /** The address of a post on the web, to share. */
    fun postLink(post: Post) = "${Servers.current.web}/p/${post.id}"

    /** The address of a Gist on the web, to share: the page the web app has for it, which opens the app where it is installed. */
    fun gistLink(id: String) = gistLink(Servers.current.web, id)
}

/** What a member is told when a link leads to Games and Games is not open to them (the web says the same). */
const val GAMES_NOT_OPEN = "Games is not open to you yet. Some members are trying it out first."

/** A Gist's page on the site at [web] (`/gists/:id`, as `routeOf` reads it back). */
fun gistLink(web: String, id: String) = "$web/gists/$id"

val LocalApp = staticCompositionLocalOf<AppState> { error("AppState is provided by App()") }

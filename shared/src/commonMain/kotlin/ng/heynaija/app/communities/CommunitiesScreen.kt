package ng.heynaija.app.communities

import ng.heynaija.app.platform.LocalTabBarClearance
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.Community
import ng.heynaija.app.api.CommunityRef
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.mediaUrl
import ng.heynaija.app.games.chess.CommunityChessLine
import ng.heynaija.app.launchCatching
import ng.heynaija.app.nav.Route
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.posts.PostList
import ng.heynaija.app.posts.PostListViewModel
import ng.heynaija.app.schools.TextAction
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.CommunitiesSkeletonList
import ng.heynaija.app.ui.CommunityDetailSkeleton
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.PostButton
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.ui.plural
import ng.heynaija.app.ui.postButtonRoom

/** A community's photo, or its first letter on the sage wash. */
@Composable
fun CommunityMark(community: Community, size: Dp) {
    val colors = HeyNaija.colors
    Box(Modifier.size(size).clip(Radii.control).background(colors.accentSoft), contentAlignment = Alignment.Center) {
        if (community.photo != null) {
            AsyncImage(mediaUrl(community.photo, "256"), null, Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            Text(community.name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = colors.accentStrong)
        }
    }
}

/** What joining, leaving and announcements need of the app: given on their own, so tests can make them without it. */
internal class CommunityCalls(
    val api: HeyNaijaApi,
    val scope: CoroutineScope,
    val say: (String) -> Unit,
    /** Runs the block for a member, or sends a visitor to sign in. */
    val asMember: (() -> Unit) -> Unit,
) {
    constructor(app: AppState) : this(app.api, app.scope, app::say, { block -> app.requireMember { block() } })

    /**
     * Joining and leaving, at once on screen and put back if the API says no. [joined] runs
     * once the API has the membership. Leaving takes the community's announcements away (ADR 0029).
     */
    fun membership(community: Community, update: (Community) -> Unit, joined: suspend () -> Unit = {}) = asMember {
        val on = !community.viewerIsMember
        update(
            community.copy(
                viewerIsMember = on,
                memberCount = community.memberCount + if (on) 1 else -1,
                viewerGetsAnnouncements = if (on) community.viewerGetsAnnouncements else null,
            ),
        )
        scope.launchCatching(say, if (on) "You could not join ${community.name}." else "You could not leave ${community.name}.") {
            try {
                api.setMembership(community.slug, on)
                say(if (on) "Joined ${community.name}" else "Left ${community.name}")
            } catch (e: Exception) {
                update(community)
                throw e
            }
            if (on) joined()
        }
    }

    /** Turning a community's announcements on or off for yourself (ADR 0029), at once on screen and put back if the API says no. */
    fun announcements(community: Community, update: (Community) -> Unit) = asMember {
        val on = community.viewerGetsAnnouncements != true
        update(community.copy(viewerGetsAnnouncements = on))
        scope.launchCatching(say, "That did not save. Check your connection and try again.") {
            try {
                api.setAnnouncements(community.slug, on)
                say(if (on) "Announcements from ${community.name} are on" else "Announcements from ${community.name} are off")
            } catch (e: Exception) {
                update(community)
                throw e
            }
        }
    }
}

data class CommunitiesState(val communities: List<Community> = emptyList(), val loaded: Boolean = false, val failed: Boolean = false)

class CommunitiesViewModel(private val app: AppState) : ViewModel() {
    private val _state = MutableStateFlow(CommunitiesState())
    val state: StateFlow<CommunitiesState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                _state.value = CommunitiesState(app.api.communities(), loaded = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(failed = true) }
            }
        }
    }

    /** A pull: the list again. It throws if that fails, and what is shown stays. */
    suspend fun reload() {
        _state.value = CommunitiesState(app.api.communities(), loaded = true)
    }

    fun toggle(community: Community) = CommunityCalls(app).membership(community, { changed ->
        _state.update { s -> s.copy(communities = s.communities.map { if (it.id == changed.id) changed else it }) }
    })
}

@Composable
fun CommunitiesScreen() {
    val app = LocalApp.current
    val viewModel = viewModel(key = "communities") { CommunitiesViewModel(app) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopBar("Communities")
        when {
            !state.loaded && state.failed -> Problem("Communities could not be loaded. Check your connection and try again.", viewModel::load)
            !state.loaded -> CommunitiesSkeletonList()
            else -> PullToRefresh(viewModel::reload) {
                LazyColumn(contentPadding = PaddingValues(start = ListGutter, end = ListGutter, top = ListGutter, bottom = ListGutter + LocalTabBarClearance.current), verticalArrangement = Arrangement.spacedBy(ListGutter)) {
                    item {
                        Text(
                            "Places for a city, a subject or a shared interest. Join the ones you care about and their posts come to your Following feed.",
                            Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = HeyNaija.colors.muted,
                        )
                    }
                    if (app.me?.has("findYourSet") == true) item(key = "schools") { SchoolsCard() }
                    items(state.communities, key = { it.id }) { community ->
                        CommunityCard(community, onToggle = { viewModel.toggle(community) })
                    }
                }
            }
        }
    }
}

/** Find your set and Your circles (ADR 0050, 0053), where members look for their people (ADR 0055), as on the web. */
@Composable
private fun SchoolsCard() {
    val navigator = LocalApp.current.navigator
    val colors = HeyNaija.colors
    Card(onClick = { navigator.push(Route.Schools) }) {
        Row(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 6.dp)) {
            Box(Modifier.size(48.dp).clip(Radii.control).background(colors.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.School, null, Modifier.size(22.dp), tint = colors.accentStrong)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Find your set", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(
                    "The people you went to school with, and a private circle for your set.",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    TextAction("Your schools", { navigator.push(Route.Schools) })
                    TextAction("Your circles", { navigator.push(Route.Circles) })
                }
            }
        }
    }
}

/**
 * As on the web: the mark beside the name and member count, the description across
 * the card under them, and a footer with the way in and the join button.
 */
@Composable
private fun CommunityCard(community: Community, onToggle: () -> Unit) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    Card(onClick = { app.navigator.push(Route.Community(community.slug)) }) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CommunityMark(community, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(community.name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(plural(community.memberCount, "member"), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = colors.muted)
                }
            }
            if (community.description.isNotBlank()) {
                Text(
                    community.description,
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(Modifier.padding(top = 14.dp), color = colors.line)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Explore community ↗",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accentStrong,
                )
                JoinButton(community, onToggle)
            }
        }
    }
}

@Composable
private fun JoinButton(community: Community, onToggle: () -> Unit) {
    if (community.viewerIsMember) SecondaryButton("Joined", onToggle) else PrimaryButton("Join", onToggle)
}

data class CommunityState(val community: Community? = null, val failed: Boolean = false, val missing: Boolean = false)

/** A community's page. Given only what it needs, so tests can make one without the app. */
class CommunityViewModel internal constructor(private val calls: CommunityCalls, private val slug: String) : ViewModel() {
    constructor(app: AppState, slug: String) : this(CommunityCalls(app), slug)

    private val _state = MutableStateFlow(CommunityState())
    val state: StateFlow<CommunityState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                _state.value = CommunityState(calls.api.community(slug))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                _state.value = CommunityState(failed = e.status != 404, missing = e.status == 404)
            } catch (e: Exception) {
                _state.value = CommunityState(failed = true)
            }
        }
    }

    /** With a pull on the posts: the header's counts and words again. A failure keeps what is shown. */
    fun refresh() {
        viewModelScope.launch {
            try {
                val community = calls.api.community(slug)
                _state.update { it.copy(community = community) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The posts' own pull says when the connection is down.
            }
        }
    }

    fun toggle() {
        val community = _state.value.community ?: return
        calls.membership(community, { changed -> _state.update { it.copy(community = changed) } }, joined = ::readAnnouncements)
    }

    /**
     * The bell for the community's announcements, after joining. Before joining the API says
     * nothing of them (null), and only it knows whether there are any to be told of, so it is
     * asked again. A failure leaves the bell out until the page is loaded again: they have joined.
     */
    private suspend fun readAnnouncements() {
        val fresh = try {
            calls.api.community(slug)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        // Not if they have left again since.
        _state.update { s ->
            s.copy(community = s.community?.let { if (it.viewerIsMember) it.copy(viewerGetsAnnouncements = fresh.viewerGetsAnnouncements) else it })
        }
    }

    fun toggleAnnouncements() {
        val community = _state.value.community ?: return
        calls.announcements(community) { changed -> _state.update { it.copy(community = changed) } }
    }
}

@Composable
fun CommunityScreen(slug: String) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "community-$slug") { CommunityViewModel(app, slug) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val community = state.community
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(community?.name ?: "Community", onBack = { app.navigator.pop() })
            when {
                state.missing -> Problem("This community does not exist.", onRetry = null)
                community == null && state.failed -> Problem("This community could not be loaded. Check your connection and try again.", viewModel::load)
                community == null -> CommunityDetailSkeleton()
                else -> {
                    val posts = viewModel(key = "community-$slug-posts") {
                        PostListViewModel(load = { cursor -> app.api.communityPosts(slug, cursor) }, changes = app.changes, refreshOnPost = true)
                    }
                    // Where only an automated account starts posts, a line says so instead of the Post button.
                    val notice = botOnlyNotice(community.slug)
                    PostList(posts, empty = "Nothing has been posted in ${community.name} yet.", bottomPadding = if (notice == null) postButtonRoom() else 0.dp, onRefresh = viewModel::refresh) {
                        item(key = "header") { Header(community, viewModel::toggle, viewModel::toggleAnnouncements) }
                        if (notice != null) item(key = "bot-only") { Notice(notice) }
                    }
                }
            }
        }
        if (community?.viewerIsMember == true && !isBotOnly(community.slug)) {
            PostButton("Post in ${community.name}") { app.navigator.push(Route.Compose(community = CommunityRef(community.slug, community.name))) }
        }
    }
}

/** A boxed note in the sage wash, as the web's `.notice`. */
@Composable
private fun Notice(text: String) {
    val colors = HeyNaija.colors
    Text(
        text,
        Modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .background(colors.accentSoft)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.brandDeep,
    )
}

@Composable
private fun Header(community: Community, onToggle: () -> Unit, onAnnouncements: () -> Unit) {
    val colors = HeyNaija.colors
    var rules by remember { mutableStateOf(false) }
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CommunityMark(community, 56.dp)
                Spacer(Modifier.weight(1f))
                // A member's own choice to be told when a moderator notifies everyone here.
                val told = community.viewerGetsAnnouncements
                if (community.viewerIsMember && told != null) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(Radii.control)
                            .border(1.dp, colors.lineStrong, Radii.control)
                            .clickable(onClickLabel = if (told) "Turn announcements off" else "Turn announcements on", onClick = onAnnouncements),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (told) Icons.Bell else Icons.BellOff,
                            if (told) "Announcements from this community are on" else "Announcements from this community are off",
                            Modifier.size(18.dp),
                            tint = if (told) colors.ink else colors.muted,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                JoinButton(community, onToggle)
            }
            Spacer(Modifier.height(12.dp))
            Text(community.name, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
            Text(plural(community.memberCount, "member"), style = MaterialTheme.typography.labelSmall, color = colors.muted)
            if (community.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(community.description, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            }
            if (community.rules.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    if (rules) "Hide the rules" else "Read the rules",
                    Modifier.clickable { rules = !rules }.padding(vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accentStrong,
                )
                if (rules) Text(community.rules, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            }
            if (community.moderators.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Moderated by " + community.moderators.joinToString(", ") { "@$it" },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }
            // Its Lichess team and next tournament (ADR 0028, phase 6), for a member with Games.
            CommunityChessLine(community.slug)
        }
    }
}

package ng.heynaija.app.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.FollowList
import ng.heynaija.app.api.FollowListAnswer
import ng.heynaija.app.api.FollowListMember
import ng.heynaija.app.api.ListHidden
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.WholeTabBarOn
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Avatar
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.FounderBadge
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.NotificationsSkeletonList
import ng.heynaija.app.ui.OfficialBadge
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.PullToRefresh
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar

// The lists of people on a profile (ADR 0046 in the web repository), as the web shows
// them (apps/web/lib/follow-lists.ts and app/ui/follow-list.tsx): X's tabs, newest
// follow first, and a Follow button on each row that works in place.

/** The tabs a viewer gets: Followers you know only on someone else's profile, where it means something. */
fun tabsFor(isSelf: Boolean): List<FollowList> =
    if (isSelf) listOf(FollowList.Followers, FollowList.Following) else FollowList.entries

/** What an empty list says, about yourself or about them: its title, then a line under it. */
fun emptyListWords(list: FollowList, handle: String, isSelf: Boolean): Pair<String, String> {
    val who = "@$handle"
    return when (list) {
        FollowList.Followers ->
            if (isSelf) "You have no followers yet" to "When someone follows you, they show here."
            else "$who has no followers yet" to "When someone follows them, they show here."
        FollowList.Following ->
            if (isSelf) "You are not following anyone yet" to "When you follow someone, they show here."
            else "$who is not following anyone yet" to "When they follow someone, that person shows here."
        FollowList.Known -> "Nobody you follow follows $who" to "Their other followers are under Followers."
    }
}

/** One list on the screen: the people so far, and where its next page starts. */
data class PeopleState(
    val members: List<FollowListMember> = emptyList(),
    /** Where the next page starts; null once the last page is in. */
    val cursor: String? = null,
    /** The first page has arrived. */
    val loaded: Boolean = false,
    /** A page is on its way. */
    val loading: Boolean = false,
    /** The last page asked for did not come; [FollowListsViewModel.retry] asks again. */
    val failed: Boolean = false,
    /** The API hides this list from the viewer. */
    val hidden: ListHidden? = null,
    /** There is no such member for the viewer. */
    val missing: Boolean = false,
)

/**
 * A profile's lists, a page at a time as the reader scrolls, starting on [first].
 * Each list loads when its tab is first shown, and stays as it was when the reader
 * comes back to it. A follow from any row changes that person in every list at once;
 * if the API says no, it changes back and [say] says so. [calls] is where follows
 * run: the app's own scope, so that leaving the screen does not cut one off.
 */
class FollowListsViewModel(
    first: FollowList,
    private val load: suspend (list: FollowList, cursor: String?) -> FollowListAnswer,
    private val setFollow: suspend (handle: String, on: Boolean) -> Unit,
    private val say: (String) -> Unit,
    private val calls: CoroutineScope? = null,
) : ViewModel() {
    private val _selected = MutableStateFlow(first)
    val selected: StateFlow<FollowList> = _selected.asStateFlow()

    private val _lists = MutableStateFlow(FollowList.entries.associateWith { PeopleState() })
    val lists: StateFlow<Map<FollowList, PeopleState>> = _lists.asStateFlow()

    /** Where each list is scrolled to: kept here, so a profile opened from it comes back to the same place. */
    val scroll: Map<FollowList, LazyListState> = FollowList.entries.associateWith { LazyListState() }

    private val jobs = mutableMapOf<FollowList, Job>()

    /** People whose follow is on its way: another tap on them waits for it, as on the web. */
    private val busy = mutableSetOf<String>()

    init {
        select(first)
    }

    /** Shows [list], and loads its first page if it has none yet (or that page failed). */
    fun select(list: FollowList) {
        _selected.value = list
        if (!_lists.value.getValue(list).loaded) loadPage(list)
    }

    /** The next page of [list], unless one is on its way, the last one failed, or there is none. */
    fun loadMore(list: FollowList) {
        val state = _lists.value.getValue(list)
        if (state.loaded && !state.failed && state.cursor != null) loadPage(list)
    }

    /**
     * A pull: [list]'s first page again, in place of what is shown. It throws if that
     * fails, and what is shown stays.
     */
    suspend fun reload(list: FollowList) {
        // A page on its way would land on the old list.
        jobs[list]?.cancel()
        try {
            val answer = load(list, null)
            change(list) {
                when (answer) {
                    is FollowListAnswer.Shown -> PeopleState(members = answer.page.members, cursor = answer.page.cursor, loaded = true)
                    is FollowListAnswer.Hidden -> PeopleState(loaded = true, hidden = answer.why)
                    FollowListAnswer.Missing -> PeopleState(loaded = true, missing = true)
                }
            }
        } catch (e: Exception) {
            change(list) { it.copy(loading = false) }
            throw e
        }
    }

    /** The page that failed, again: the first, or the next. */
    fun retry(list: FollowList) = loadPage(list)

    private fun loadPage(list: FollowList) {
        if (jobs[list]?.isActive == true) return
        val cursor = _lists.value.getValue(list).cursor
        change(list) { it.copy(loading = true, failed = false) }
        jobs[list] = viewModelScope.launch {
            try {
                val answer = load(list, cursor)
                change(list) {
                    when (answer) {
                        is FollowListAnswer.Shown -> it.copy(
                            // A follow made while the reader scrolled can move someone up a page: never show them twice.
                            members = (it.members + answer.page.members).distinctBy(FollowListMember::handle),
                            cursor = answer.page.cursor,
                            loaded = true,
                            loading = false,
                        )
                        is FollowListAnswer.Hidden -> PeopleState(loaded = true, hidden = answer.why)
                        FollowListAnswer.Missing -> PeopleState(loaded = true, missing = true)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Logcat on Android, the Xcode console on iOS.
                println("HeyNaija: people could not be loaded: $e")
                change(list) { it.copy(loading = false, failed = true) }
            }
        }
    }

    /** Follows or unfollows [handle] at once, in every list here. */
    fun toggleFollow(handle: String) {
        if (handle in busy) return
        val member = _lists.value.values.firstNotNullOfOrNull { state -> state.members.firstOrNull { it.handle == handle } } ?: return
        val on = !member.viewerFollows
        busy += handle
        mark(handle, on)
        (calls ?: viewModelScope).launch {
            try {
                setFollow(handle, on)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mark(handle, !on)
                say(reasonOf(e) ?: "That did not go through.")
            } finally {
                busy -= handle
            }
        }
    }

    private fun mark(handle: String, on: Boolean) = _lists.update { lists ->
        lists.mapValues { (_, state) ->
            state.copy(members = state.members.map { if (it.handle == handle) it.copy(viewerFollows = on) else it })
        }
    }

    private fun change(list: FollowList, update: (PeopleState) -> PeopleState) =
        _lists.update { it + (list to update(it.getValue(list))) }
}

/** Ask for the next page this many people before the end, so scrolling rarely waits. */
private const val PREFETCH = 5

/** A profile's people, on [list]'s tab; [name] is the member's own, when the screen that opened this knew it. */
@Composable
fun FollowListsScreen(handle: String, list: FollowList, name: String?) {
    val app = LocalApp.current
    val isSelf = app.me?.handle.equals(handle, ignoreCase = true)
    val tabs = tabsFor(isSelf)
    val viewModel = viewModel(key = "follows-$handle") {
        FollowListsViewModel(
            // Your own followers are all people you know.
            first = if (list in tabs) list else FollowList.Followers,
            load = { l, cursor -> app.api.followList(handle, l, cursor) },
            setFollow = { h, on -> app.api.setFollow(h, on) },
            say = app::say,
            calls = app.scope,
        )
    }
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Swiping sideways moves between the lists, as on Home; a tapped tab slides there.
    val pager = rememberPagerState(initialPage = tabs.indexOf(selected).coerceAtLeast(0)) { tabs.size }
    LaunchedEffect(pager, tabs) {
        // Past halfway, the list coming in is the one shown, and it loads if it has not yet.
        snapshotFlow { pager.currentPage }.collect { page -> tabs.getOrNull(page)?.let(viewModel::select) }
    }

    WholeTabBarOn(selected)
    Column(Modifier.fillMaxSize()) {
        TopBar(null, onBack = { app.navigator.pop() }, content = { Title(handle, name?.takeIf { it.isNotBlank() }) })
        if (lists.getValue(selected).missing) {
            Problem("There is no member called @$handle.", onRetry = null)
        } else {
            Tabs(tabs, tabs.getOrElse(pager.targetPage) { selected }) { tab ->
                val page = tabs.indexOf(tab)
                if (page >= 0) scope.launch { pager.animateScrollToPage(page) }
            }
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), key = { tabs[it].name }) { page ->
                val list = tabs[page]
                People(handle, isSelf, list, lists.getValue(list), viewModel)
            }
        }
    }
}

@Composable
private fun Title(handle: String, name: String?) {
    val colors = HeyNaija.colors
    Column {
        Text(name ?: "@$handle", style = MaterialTheme.typography.titleLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (name != null) Text("@$handle", style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The lists' tabs, X's: the chosen one in ink over a short accent line, as a game's
 * tabs are. Spread across the bar, and scrolled sideways when large text makes them
 * wider than the screen.
 */
@Composable
private fun Tabs(tabs: List<FollowList>, selected: FollowList, onSelect: (FollowList) -> Unit) {
    val colors = HeyNaija.colors
    Column(Modifier.background(colors.bg)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            for (tab in tabs) {
                val on = tab == selected
                Column(
                    Modifier
                        .selectable(selected = on, role = Role.Tab, onClick = { onSelect(tab) })
                        .padding(start = 12.dp, end = 12.dp, top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        tab.tab,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) colors.ink else colors.muted,
                        maxLines = 1,
                    )
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .width(32.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (on) colors.accent else colors.bg),
                    )
                }
            }
        }
        HorizontalDivider(color = colors.line)
    }
}

@Composable
private fun People(handle: String, isSelf: Boolean, list: FollowList, state: PeopleState, viewModel: FollowListsViewModel) {
    val app = LocalApp.current
    when {
        state.hidden == ListHidden.Blocked -> Notice(
            Icons.Lock,
            "You blocked @$handle",
            "Unblock them on their profile to see who follows them and whom they follow.",
        ) {
            SecondaryButton("Go to their profile", { app.navigator.returnTo(Route.Profile(handle)) })
        }
        state.hidden == ListHidden.OnlyTheirs -> Notice(Icons.Lock, "Only @$handle can see this list", "The number of people stays on their profile.")
        !state.loaded && state.failed -> Problem("This list could not be loaded. Check your connection and try again.", { viewModel.retry(list) })
        !state.loaded -> NotificationsSkeletonList()
        // Someone may have followed since: a pull looks again.
        state.members.isEmpty() -> PullToRefresh({ viewModel.reload(list) }) {
            val (title, detail) = emptyListWords(list, handle, isSelf)
            Notice(Icons.People, title, detail)
        }
        else -> PeopleList(list, state, viewModel)
    }
}

@Composable
private fun PeopleList(list: FollowList, state: PeopleState, viewModel: FollowListsViewModel) {
    val scroll = viewModel.scroll.getValue(list)
    LaunchedEffect(scroll, list) {
        snapshotFlow {
            val info = scroll.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            // The count is part of the key, so a page that leaves us near the end asks again.
            (last >= info.totalItemsCount - PREFETCH) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (nearEnd, _) -> if (nearEnd) viewModel.loadMore(list) }
    }
    PullToRefresh({ viewModel.reload(list) }) {
        LazyColumn(
            state = scroll,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ListGutter, end = ListGutter, top = ListGutter, bottom = 32.dp + LocalTabBarClearance.current),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.members, key = { it.handle }, contentType = { "person" }) { member ->
                PersonRow(member) { viewModel.toggleFollow(member.handle) }
            }
            item(key = "footer") { Footer(state) { viewModel.retry(list) } }
        }
    }
}

@Composable
private fun Footer(state: PeopleState, onRetry: () -> Unit) {
    val colors = HeyNaija.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        when {
            state.failed -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "More people could not be loaded. Check your connection and try again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Try again", onRetry)
            }
            state.loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
    }
}

/** One person: picture, name and badges, @handle, "Follows you", the bio, and a Follow button. Tapped, their profile. */
@Composable
private fun PersonRow(member: FollowListMember, onToggle: () -> Unit) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    Card(onClick = { app.navigator.push(Route.Profile(member.handle)) }) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
            Avatar(member.handle, member.avatar, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                member.displayName ?: "@${member.handle}",
                                Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (member.identityBadge) {
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Verified, "Identity verified", Modifier.size(16.dp), tint = colors.accentStrong)
                            }
                            if (member.founder) {
                                Spacer(Modifier.width(4.dp))
                                FounderBadge(plain = true)
                            }
                            if (member.automatedBadge) {
                                Spacer(Modifier.width(2.dp))
                                OfficialBadge(member.handle)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (member.displayName != null) {
                                Text(
                                    "@${member.handle}",
                                    Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (member.followsYou) {
                                if (member.displayName != null) Spacer(Modifier.width(8.dp))
                                FollowsYou()
                            }
                        }
                    }
                    // No button on your own row.
                    if (!member.isSelf) {
                        Spacer(Modifier.width(10.dp))
                        FollowButton(member.handle, member.viewerFollows, onToggle)
                    }
                }
                if (member.bio.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(member.bio, style = MaterialTheme.typography.bodyMedium, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun FollowsYou() {
    val colors = HeyNaija.colors
    Text(
        "Follows you",
        Modifier.clip(Radii.chip).background(colors.panel).padding(horizontal = 6.dp),
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 18.sp),
        color = colors.muted,
        maxLines = 1,
    )
}

/** Follow, or Following; a screen reader hears whom it is for ("Follow @ada"), as on the web. Also in Find your set's lists. */
@Composable
internal fun FollowButton(handle: String, following: Boolean, onClick: () -> Unit) {
    val label = if (following) "Following" else "Follow"
    // One width for both words, so the row does not shift when it changes.
    val modifier = Modifier.widthIn(min = 104.dp).semantics { contentDescription = "$label @$handle" }
    if (following) SecondaryButton(label, onClick, modifier) else PrimaryButton(label, onClick, modifier)
}

/** A list with nothing to show, or that is hidden: an icon, a title and a line, and what to do about it. */
@Composable
private fun Notice(icon: ImageVector, title: String, detail: String, action: (@Composable () -> Unit)? = null) {
    val colors = HeyNaija.colors
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp).clip(Radii.card).background(colors.surface).border(1.dp, colors.line, Radii.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = colors.accentStrong)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

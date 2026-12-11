package ng.heynaija.app.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ng.heynaija.app.Account
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.Community
import ng.heynaija.app.api.Suggestion
import ng.heynaija.app.communities.CommunityMark
import ng.heynaija.app.media.uploadAvatar
import ng.heynaija.app.platform.PickedImage
import ng.heynaija.app.platform.rememberImagePicker
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Avatar
import ng.heynaija.app.ui.CommunitiesSkeletonList
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.NotificationsSkeletonList
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.plural

/** The welcome steps: a photo and a name, then communities, then people. */
const val WELCOME_STEPS = 3

/** The most characters a name may have, as in Edit profile and on the web. */
const val WELCOME_NAME_MAX = 50

/**
 * The name to save when leaving the first step: what was typed, trimmed, or null
 * when it is the name they already have, so going on saves nothing. Empty means
 * "just my handle", as in Edit profile.
 */
fun welcomeNameToSave(typed: String, current: String?): String? = typed.trim().takeIf { it != (current ?: "") }

data class WelcomeState(
    val step: Int = 1,
    /** What is typed in the name field on step 1. */
    val name: String = "",
    /** A photo is being uploaded or removed. */
    val photoBusy: Boolean = false,
    val communities: List<Community> = emptyList(),
    val chosen: Set<String> = emptySet(),
    val suggestions: List<Suggestion>? = null,
    val follow: Set<String> = emptySet(),
    val busy: Boolean = false,
    val error: String? = null,
)

/** The welcome steps a newcomer goes through once (OnboardingService in the API). */
class WelcomeViewModel(private val app: AppState) : ViewModel() {
    private val _state = MutableStateFlow(WelcomeState(name = app.me?.displayName ?: ""))
    val state: StateFlow<WelcomeState> = _state.asStateFlow()

    // Whether they have typed in the name box: until then it follows their saved name.
    private var nameTyped = false

    init {
        viewModelScope.launch {
            runCatching { app.api.communities() }.onSuccess { all -> _state.update { it.copy(communities = all) } }
        }
        // At launch the app shows the member it kept from last time, then asks the server.
        // A name saved since (here, before the app was closed) arrives that way.
        viewModelScope.launch {
            app.account
                .map { (it as? Account.SignedIn)?.me?.displayName }
                .distinctUntilChanged()
                .collect { saved -> if (!nameTyped) _state.update { it.copy(name = saved ?: "") } }
        }
    }

    fun setName(name: String) {
        if (name.length > WELCOME_NAME_MAX) return
        nameTyped = true
        _state.update { it.copy(name = name) }
    }

    /** Uploads [image] as the profile photo at once, as Edit profile does. */
    fun uploadPhoto(image: PickedImage) = photo("The photo could not be uploaded. Try again.") {
        val path = uploadAvatar(app.api, image)
        app.updateMe { it.copy(avatar = path) }
    }

    fun removePhoto() = photo("The photo could not be removed. Try again.") {
        app.api.removeAvatar()
        app.updateMe { it.copy(avatar = null) }
    }

    private fun photo(failure: String, work: suspend () -> Unit) {
        _state.update { it.copy(photoBusy = true, error = null) }
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = reasonOf(e) ?: failure) }
            } finally {
                _state.update { it.copy(photoBusy = false) }
            }
        }
    }

    /**
     * Leaves the first step for communities. With [save], a changed name is saved
     * first (the photo is saved already); "Skip this step" goes on without it.
     */
    fun toCommunities(save: Boolean) {
        val me = app.me
        val name = if (save && me != null) welcomeNameToSave(_state.value.name, me.displayName) else null
        if (me == null || name == null) {
            _state.update { it.copy(step = 2, error = null) }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                // The bio is required by the API: send the one they have, unchanged.
                app.api.updateProfile(name, me.bio)
                app.updateMe { it.copy(displayName = name.ifEmpty { null }) }
                _state.update { it.copy(step = 2, busy = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = reasonOf(e) ?: "Your name could not be saved. Try again.") }
            }
        }
    }

    fun toggleCommunity(slug: String) = _state.update { s -> s.copy(chosen = if (slug in s.chosen) s.chosen - slug else s.chosen + slug) }

    fun toggleFollow(handle: String) = _state.update { s -> s.copy(follow = if (handle in s.follow) s.follow - handle else s.follow + handle) }

    fun toPeople() {
        _state.update { it.copy(step = 3, suggestions = null, error = null) }
        viewModelScope.launch {
            val suggestions = runCatching { app.api.suggestions(_state.value.chosen.toList()) }.getOrDefault(emptyList())
            _state.update { it.copy(suggestions = suggestions) }
        }
    }

    fun back() = _state.update { it.copy(step = (it.step - 1).coerceAtLeast(1), error = null) }

    fun finish(skip: Boolean) {
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val s = _state.value
                if (skip) app.api.skipOnboarding() else app.api.completeOnboarding(s.chosen.toList(), s.follow.toList())
                app.refreshMe()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = reasonOf(e) ?: "That did not save. Check your connection and try again.") }
            }
        }
    }
}

@Composable
fun WelcomeScreen() {
    val app = LocalApp.current
    val viewModel = viewModel(key = "welcome") { WelcomeViewModel(app) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = HeyNaija.colors
    val pick = rememberImagePicker { images -> images.firstOrNull()?.let(viewModel::uploadPhoto) }

    // imePadding: the name field's keyboard pushes Continue up rather than covering it.
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Step ${state.step} of $WELCOME_STEPS", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = colors.accentStrong)
            Text("Skip", Modifier.clickable(enabled = !state.busy) { viewModel.finish(skip = true) }.padding(8.dp), style = MaterialTheme.typography.labelLarge, color = colors.muted)
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                when (state.step) {
                    1 -> "Put a face to your name"
                    2 -> "Find your places"
                    else -> "People to follow"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = colors.ink,
            )
            Text(
                when (state.step) {
                    1 -> "Add a photo and the name people know you by, so friends can find you. Both are optional, and you can change them any time in Edit profile."
                    2 -> "Choose the communities you care about. Their posts come to your Following feed, and you can leave any time."
                    else -> "Some people in the communities you chose. Follow anyone you like; you can unfollow later."
                },
                Modifier.padding(top = 6.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
        }
        Box(Modifier.weight(1f)) {
            if (state.step == 1) {
                ProfileStep(state, onPick = { pick(1) }, onRemove = viewModel::removePhoto, onName = viewModel::setName)
            } else if (state.step == 2) {
                if (state.communities.isEmpty()) CommunitiesSkeletonList(count = 4)
                else LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.communities, key = { it.id }) { community ->
                        Choice(community.slug in state.chosen, { viewModel.toggleCommunity(community.slug) }) {
                            CommunityMark(community, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(community.name, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                                Text(community.description.ifBlank { plural(community.memberCount, "member") }, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                val suggestions = state.suggestions
                when {
                    suggestions == null -> NotificationsSkeletonList(count = 5)
                    suggestions.isEmpty() -> Text(
                        "No suggestions yet. You will find people in the communities and on Discover.",
                        Modifier.padding(20.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    else -> LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(suggestions, key = { it.handle }) { person ->
                            Choice(person.handle in state.follow, { viewModel.toggleFollow(person.handle) }) {
                                Avatar(person.handle, person.avatar, 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(person.displayName ?: "@${person.handle}", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                                    val why = when (person.reason?.kind) {
                                        "moderator" -> "Moderates ${person.reason.community?.name}"
                                        "community" -> "In ${person.reason.community?.name}"
                                        else -> "New on HeyNaija"
                                    }
                                    Text(person.bio.ifBlank { why }, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.line)
        Column(Modifier.navigationBarsPadding().padding(16.dp)) {
            state.error?.let { Text(it, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.danger) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.step == 1) SecondaryButton("Skip this step", { viewModel.toCommunities(save = false) }, enabled = !state.busy)
                else SecondaryButton("Back", viewModel::back)
                PrimaryButton(
                    if (state.step == WELCOME_STEPS) "Finish" else "Continue",
                    {
                        when (state.step) {
                            1 -> viewModel.toCommunities(save = true)
                            2 -> viewModel.toPeople()
                            else -> viewModel.finish(skip = false)
                        }
                    },
                    Modifier.weight(1f),
                    // A photo still uploading would otherwise be left behind on step 2.
                    enabled = !state.photoBusy,
                    busy = state.busy,
                )
            }
        }
    }
}

/** Step 1: the photo (saved as soon as it is chosen), the name, and how a post of theirs will look. */
@Composable
private fun ProfileStep(state: WelcomeState, onPick: () -> Unit, onRemove: () -> Unit, onName: (String) -> Unit) {
    val app = LocalApp.current
    // Watched, not read once: the photo the server has can arrive after this is drawn.
    val account by app.account.collectAsStateWithLifecycle()
    val me = (account as? Account.SignedIn)?.me ?: return
    val colors = HeyNaija.colors
    val name = state.name.trim()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Avatar(me.handle, me.avatar, 72.dp)
                if (state.photoBusy) CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 2.dp)
            }
            // Always as tall as both buttons, so the page does not jump down when an
            // upload finishes and "Remove photo" appears. The hidden pair only sets
            // the size: screen readers skip it and it cannot be pressed.
            Box(contentAlignment = Alignment.CenterStart) {
                Column(Modifier.alpha(0f).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Change photo", {}, enabled = false)
                    SecondaryButton("Remove photo", {}, enabled = false)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(if (me.avatar == null) "Add a photo" else "Change photo", onPick, enabled = !state.photoBusy)
                    if (me.avatar != null) SecondaryButton("Remove photo", onRemove, enabled = !state.photoBusy, danger = true)
                }
            }
        }
        Text(
            "A clear photo of your face helps people you know recognise you.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Field(state.name, onName, label = "Your name", placeholder = "How your name is shown")
            Text(
                "Shown next to your handle. Leave it empty to use just your handle.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("How your posts will look", style = MaterialTheme.typography.labelMedium, color = colors.muted)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(Radii.card)
                    .background(colors.surface)
                    .border(1.dp, colors.line, Radii.card)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(me.handle, me.avatar, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name.ifEmpty { "@${me.handle}" }, style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (name.isNotEmpty()) Text("@${me.handle}", style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Choice(selected: Boolean, onToggle: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val colors = HeyNaija.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Radii.card)
            .background(if (selected) colors.accentSoft else colors.surface)
            .border(1.dp, if (selected) colors.accent else colors.line, Radii.card)
            .clickable(onClick = onToggle)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(24.dp).clip(Radii.chip).background(if (selected) colors.accent else colors.surface).border(1.dp, if (selected) colors.accent else colors.lineStrong, Radii.chip),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Check, null, Modifier.size(16.dp), tint = colors.accentInk)
        }
    }
}

package ng.heynaija.app.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.PostChange
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.CommunityRef
import ng.heynaija.app.circles.CircleWriting
import ng.heynaija.app.circles.circleComposerText
import ng.heynaija.app.circles.circlePlaceholder
import ng.heynaija.app.circles.circlePostRefusal
import ng.heynaija.app.api.LinkPreview
import ng.heynaija.app.api.MemberSummary
import ng.heynaija.app.api.NewGif
import ng.heynaija.app.api.NewPoll
import ng.heynaija.app.api.NewPost
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.QuotedPost
import ng.heynaija.app.api.StoryDraft
import ng.heynaija.app.api.TextLink
import ng.heynaija.app.api.mediaFile
import ng.heynaija.app.api.mediaUrl
import ng.heynaija.app.communities.isBotOnly
import ng.heynaija.app.communities.postableCommunities
import ng.heynaija.app.media.GifSearchItem
import ng.heynaija.app.media.awaitVideo
import ng.heynaija.app.media.rejectionText
import ng.heynaija.app.media.sendVideo
import ng.heynaija.app.media.uploadPostImage
import ng.heynaija.app.media.videoProblem
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.PickedImage
import ng.heynaija.app.platform.PickedVideo
import ng.heynaija.app.platform.rememberImagePicker
import ng.heynaija.app.platform.rememberReducedMotion
import ng.heynaija.app.platform.rememberVideoPicker
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.Floating
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Avatar
import ng.heynaija.app.ui.announcementWait
import ng.heynaija.app.ui.clock
import ng.heynaija.app.ui.rememberNow
import ng.heynaija.app.ui.FounderBadge
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.LINK_WORDS_MAX
import ng.heynaija.app.ui.LinkCard
import ng.heynaija.app.ui.ShortLink
import ng.heynaija.app.ui.addressAt
import ng.heynaija.app.ui.expand
import ng.heynaija.app.ui.firstAddress
import ng.heynaija.app.ui.jsTrim
import ng.heynaija.app.ui.linkLabel
import ng.heynaija.app.ui.linkRanges
import ng.heynaija.app.ui.linkToAdd
import ng.heynaija.app.ui.moveLinks
import ng.heynaija.app.ui.moveLinksOver
import ng.heynaija.app.ui.shorten
import ng.heynaija.app.ui.toPost
import ng.heynaija.app.ui.wordsRefusal
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.QuotedGifThumb
import ng.heynaija.app.ui.QuotedPostCard
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.ui.stillOf

/** The API counts characters as people see them (graphemes); a little under counts code points. */
private const val TEXT_MAX = 1000
private const val IMAGES_MAX = 4
private const val POLL_OPTIONS_MAX = 4
private const val POLL_OPTION_MAX = 80

/** A picture on its way into the post. */
data class DraftImage(
    val key: Int,
    val picked: PickedImage,
    val mediaId: String? = null,
    val failed: String? = null,
) {
    val ready get() = mediaId != null
}

/** A video on its way into the post: [stage] is 'uploading', 'processing', 'ready', 'held', 'rejected' or 'failed'. */
data class DraftVideo(
    val picked: PickedVideo,
    val mediaId: String? = null,
    val progress: Float = 0f,
    val stage: String = "uploading",
    val error: String? = null,
    val canRetry: Boolean = false,
) {
    val ready get() = stage == "ready"
}

data class PollDraft(val options: List<String> = listOf("", ""), val multiple: Boolean = false, val expiresIn: String = "7_days")

/** A GIF chosen from GIPHY or KLIPY, with an optional description. */
data class DraftGif(
    val provider: String,
    val id: String,
    val previewUrl: String,
    val stillUrl: String,
    val width: Int,
    val height: Int,
    val description: String = "",
)

data class ComposeState(
    val text: String = "",
    val images: List<DraftImage> = emptyList(),
    val video: DraftVideo? = null,
    val gif: DraftGif? = null,
    val poll: PollDraft? = null,
    val community: CommunityRef? = null,
    /** The communities the member may post in: joined, and not one only an automated account starts posts in. */
    val joined: List<CommunityRef> = emptyList(),
    val audience: String = "everyone",
    /** Marked sensitive (ADR 0020); sent only while the mark is offered ([offersMark]). */
    val sensitive: Boolean = false,
    /**
     * The communities whose members the writer may notify of a new post (ADR 0029),
     * as one of their moderators, by slug: each with when it can next be done, or
     * null if it can now.
     */
    val announcers: Map<String, String?> = emptyMap(),
    /** Notify every member of [community]; sent only while that is offered for it. */
    val announce: Boolean = false,
    /** The link drawn short in the box once its card shows; posted in full. */
    val short: ShortLink? = null,
    /** Links behind words (the Link button), placed in [text] and moved with it as it is edited. */
    val wordLinks: List<TextLink> = emptyList(),
    /** The Link button's panel, while open. */
    val linkPanel: LinkPanel? = null,
    val posting: Boolean = false,
    val error: String? = null,
) {
    /** The text as it will be posted, trimmed, with the links behind words moved to match. */
    val sent: Pair<String, List<TextLink>> get() = toPost(text, short, wordLinks)
}

/**
 * The Link button's panel: the words to carry the link (optional), the address, and why
 * it cannot be added. [start]..[end] is where in the box the link goes: the selection when
 * the panel opened. On a phone the box loses its selection once a panel field takes focus,
 * so it is kept here, and follows the caret only when the box's text is edited meanwhile.
 */
data class LinkPanel(val words: String = "", val link: String = "", val error: String? = null, val start: Int = 0, val end: Int = 0) {
    /** The place for the link after [from] until [to] of the box's text was replaced by [inserted] characters. */
    fun over(from: Int, to: Int, inserted: Int): LinkPanel {
        val place = moveLinksOver(listOf(TextLink(start, end - start, "")), from, to, inserted).firstOrNull()
            ?: return copy(start = from + inserted, end = from + inserted)
        return copy(start = place.start, end = place.start + place.length)
    }
}

/**
 * The Link panel opening over [start]..[end] of [text] (either way round). Words selected
 * there carry the link; with none, the words it held when it last closed ([kept]) come
 * back, and so does its address.
 */
fun linkPanelFor(text: String, start: Int, end: Int, kept: LinkPanel?): LinkPanel {
    val from = minOf(start, end).coerceIn(0, text.length)
    val to = maxOf(start, end).coerceIn(0, text.length)
    val selected = jsTrim(text.substring(from, to)).takeUnless { '\r' in it || '\n' in it }.orEmpty()
    return LinkPanel(words = selected.ifEmpty { kept?.words.orEmpty() }, link = kept?.link.orEmpty(), start = from, end = to)
}

/** What to keep of the Link panel when it closes without adding: what was typed in it, if anything. */
fun LinkPanel.kept(): LinkPanel? = takeIf { words.isNotBlank() || link.isNotBlank() }?.copy(error = null)

/** The card the first link in the box will have, for the address as written. */
data class FoundPreview(val written: String, val preview: LinkPreview)

/**
 * Whether the composer offers to mark the post sensitive: once pictures, a video, a GIF
 * or a link card with a picture ([card], the one showing) is there, as on the web. With
 * none there is nothing to cover.
 */
fun offersMark(s: ComposeState, card: LinkPreview?): Boolean =
    s.images.isNotEmpty() || s.video != null || s.gif != null || card?.image != null

/** What to tell the author when the API refuses their links behind words (`text_links_invalid`), as the web does. */
const val TEXT_LINKS_REFUSED =
    "One of your links cannot be posted. Its words must be on one line, cannot be a web address, and cannot include a mention or a hashtag."

private val POLL_LENGTHS = listOf("1_day" to "1 day", "3_days" to "3 days", "7_days" to "1 week", "30_days" to "30 days", "never" to "No end")
private val AUDIENCES = listOf(
    "everyone" to "Everyone can reply",
    "following" to "People you follow can reply",
    "mentioned" to "Only people you mention can reply",
)

/** Code points, as near as the app gets to the API's grapheme count without a segmenter. */
fun visibleLength(text: String): Int = text.codePointCountCompat()

private fun String.codePointCountCompat(): Int {
    var count = 0
    var i = 0
    while (i < length) {
        if (this[i].isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) i += 2 else i++
        count++
    }
    return count
}

class ComposeViewModel(private val app: AppState, private val route: Route.Compose) : ViewModel() {
    // A community only an automated account posts in is never chosen, even if a route names it.
    private val _state = MutableStateFlow(
        ComposeState(
            text = route.edit?.text ?: route.draft?.text.orEmpty(),
            wordLinks = route.edit?.wordLinks.orEmpty(),
            community = route.community?.takeUnless { isBotOnly(it.slug) },
        ),
    )
    val state: StateFlow<ComposeState> = _state.asStateFlow()
    private val uploads = mutableMapOf<Int, Job>()
    private var nextKey = 0
    /** What the Link panel held when it last closed without adding: opening it again brings it back. */
    private var keptLink: LinkPanel? = null
    /** The poll last taken off the post: putting a poll back brings its choices back, as on the web. */
    private var keptPoll: PollDraft? = null

    private val _mentions = MutableStateFlow<List<MemberSummary>>(emptyList())
    /** Members to offer for the @mention being typed; empty when there is none. */
    val mentions: StateFlow<List<MemberSummary>> = _mentions.asStateFlow()
    private var lookUp: Job? = null

    /** Asks for members a moment after typing stops; [partial] null clears the list. */
    fun suggest(partial: String?) {
        lookUp?.cancel()
        if (partial == null) {
            _mentions.value = emptyList()
            return
        }
        lookUp = viewModelScope.launch {
            delay(200)
            _mentions.value = runCatching { app.api.mentionSuggestions(partial).members.take(8) }.getOrDefault(emptyList())
        }
    }

    init {
        // Opened from a smaller box by its Link button: the panel opens over what was selected there.
        route.draft?.let { openLinkPanel(it.start, it.end) }
        if (route.replyTo == null && route.gist == null && route.edit == null) viewModelScope.launch {
            runCatching { app.api.communities() }.onSuccess { all ->
                _state.update { s ->
                    s.copy(
                        joined = postableCommunities(all),
                        announcers = all.filter { it.viewerCanAnnounce }.associate { it.slug to it.nextAnnouncementAt },
                    )
                }
            }
        }
    }

    /**
     * The box's text as typed: [was] is the field's selection before the edit and [now]
     * after it, which say where the edit was, so the links behind words move with the
     * text around them. Typing in the box while the Link panel is open moves where the
     * link goes; the box losing its selection to the panel does not.
     */
    fun setText(text: String, was: TextRange, now: TextRange) = _state.update {
        if (text == it.text) return@update it.copy(error = null)
        it.copy(
            text = text,
            wordLinks = moveLinks(it.text, text, it.wordLinks, was.start, was.end, now.max),
            linkPanel = it.linkPanel?.copy(start = now.min, end = now.max),
            error = null,
        )
    }

    /** The box's text with the card's address drawn short ([short]), in place of its first copy. */
    fun setShortened(text: String, short: ShortLink) = _state.update {
        val at = it.text.indexOf(short.url)
        if (at < 0) return@update it
        it.copy(
            text = text,
            short = short,
            wordLinks = moveLinksOver(it.wordLinks, at, at + short.url.length, short.label.length),
            linkPanel = it.linkPanel?.over(at, at + short.url.length, short.label.length),
        )
    }

    /**
     * Opens the Link button's panel for the box's selection [start]..[end] (either way
     * round), with the words selected there ready to carry the link. What it held when
     * it last closed comes back; words selected in the box come first.
     */
    fun openLinkPanel(start: Int, end: Int) {
        _state.update { it.copy(linkPanel = linkPanelFor(it.text, start, end, keptLink)) }
    }

    /** Closes the Link panel, keeping what was typed in it for the next time it opens. */
    fun closeLinkPanel() {
        keptLink = _state.value.linkPanel?.kept()
        _state.update { it.copy(linkPanel = null) }
    }

    fun setLinkPanel(change: (LinkPanel) -> LinkPanel) = _state.update { s -> s.copy(linkPanel = s.linkPanel?.let { change(it).copy(error = null) }) }

    /**
     * Puts the panel's words (or, with none, its address) over the box's selection when
     * the panel opened. Words carry the link behind them; an address gets its card and
     * short form as a pasted one does. The new text and caret, or null when the panel
     * says why not.
     */
    fun addLink(): Pair<String, Int>? {
        val s = _state.value
        val panel = s.linkPanel ?: return null
        val link = linkToAdd(panel.link)
        if (link == null) {
            _state.update { it.copy(linkPanel = panel.copy(error = "That is not a web address. Try one like example.com/page.")) }
            return null
        }
        val words = jsTrim(panel.words)
        val refusal = if (words.isNotEmpty()) wordsRefusal(words) else null
        if (refusal != null) {
            _state.update { it.copy(linkPanel = panel.copy(error = refusal)) }
            return null
        }
        val added = ng.heynaija.app.ui.addLink(s.text, panel.start, panel.end, words, link, s.wordLinks)
        keptLink = null
        _state.update { it.copy(text = added.text, wordLinks = added.links, linkPanel = null, error = null) }
        return added.text to added.caret
    }

    private val _linkPreview = MutableStateFlow<FoundPreview?>(null)
    /** The card the post will have, once the server has read the page. */
    val linkPreview: StateFlow<FoundPreview?> = _linkPreview.asStateFlow()
    private var previewFor: String? = null
    private var previewJob: Job? = null

    /** Asks for the card of [written] after a pause in typing; null clears it. */
    fun findLinkPreview(written: String?) {
        if (written == previewFor) return
        previewFor = written
        previewJob?.cancel()
        val (fresh, known) = if (written != null) LinkPreviews.known(written) else (true to null)
        _linkPreview.value = if (written != null && known != null) FoundPreview(written, known) else null
        if (written == null || fresh) return
        previewJob = viewModelScope.launch {
            delay(LINK_PREVIEW_DEBOUNCE_MS)
            val preview = LinkPreviews.ask(app.api, written) ?: return@launch
            _linkPreview.value = FoundPreview(written, preview)
        }
    }

    /**
     * The address whose card the post will have: the first link in it, written out or
     * behind words. Null while anything else is attached, as the post shows no card then.
     */
    fun previewAddress(s: ComposeState): String? {
        if (route.gist != null || route.quote != null || app.me?.has("linkPreviews") != true) return null
        if (route.edit?.let { it.hasMedia || it.quote != null || it.poll != null } == true) return null
        if (s.images.isNotEmpty() || s.video != null || s.gif != null) return null
        val (text, links) = s.sent
        val written = addressAt(text)
        val words = links.firstOrNull()
        return firstAddress(if (words != null && (written < 0 || words.start < written)) words.url else expand(s.text, s.short))
    }

    /** The card the post will have, as the composer shows it under the box; null while there is none. */
    fun shownPreview(s: ComposeState): LinkPreview? {
        val address = previewAddress(s) ?: return null
        return _linkPreview.value?.takeIf { it.written == address }?.preview
    }

    fun addImages(picked: List<PickedImage>) {
        val room = IMAGES_MAX - _state.value.images.size
        for (image in picked.take(room)) {
            val draft = DraftImage(nextKey++, image)
            _state.update { it.copy(images = it.images + draft, gif = null, poll = null) }
            upload(draft)
        }
    }

    private fun upload(draft: DraftImage) {
        uploads[draft.key] = viewModelScope.launch {
            try {
                val id = uploadPostImage(app.api, draft.picked)
                setImage(draft.key) { it.copy(mediaId = id, failed = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setImage(draft.key) { it.copy(failed = reasonOf(e) ?: "Could not upload. Tap to try again.") }
            }
        }
    }

    private fun setImage(key: Int, change: (DraftImage) -> DraftImage) =
        _state.update { s -> s.copy(images = s.images.map { if (it.key == key) change(it) else it }) }

    fun retry(image: DraftImage) {
        setImage(image.key) { it.copy(failed = null) }
        upload(image)
    }

    fun removeImage(image: DraftImage) {
        uploads.remove(image.key)?.cancel()
        _state.update { s -> s.copy(images = s.images.filterNot { it.key == image.key }) }
    }

    private var videoJob: Job? = null

    fun addVideo(picked: PickedVideo) {
        val limits = app.me?.videoLimits ?: return
        videoProblem(picked, limits)?.let { app.say(it); return }
        removeVideo()
        _state.update { it.copy(video = DraftVideo(picked), images = emptyList(), gif = null, poll = null) }
        videoJob = viewModelScope.launch { runVideo { app.api.startVideoUpload(picked.contentType, picked.bytes, picked.durationMs) } }
    }

    /** Picks up a broken upload where storage left it. */
    fun retryVideo() {
        val mediaId = _state.value.video?.mediaId ?: return
        setVideo { it.copy(stage = "uploading", error = null, canRetry = false) }
        videoJob = viewModelScope.launch { runVideo { app.api.resumeVideoUpload(mediaId) } }
    }

    private suspend fun runVideo(plan: suspend () -> ng.heynaija.app.api.VideoPlan) {
        val picked = _state.value.video?.picked ?: return
        val status = try {
            val p = plan()
            setVideo { it.copy(mediaId = p.mediaId) }
            sendVideo(app.api, picked, p) { share -> setVideo { it.copy(progress = share) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val started = _state.value.video?.mediaId != null
            setVideo {
                it.copy(
                    stage = "failed",
                    error = reasonOf(e) ?: if (started) "The upload was interrupted. Check your connection, then continue." else "The video could not be sent. Try again.",
                    canRetry = started,
                )
            }
            return
        }
        setVideo { it.copy(stage = "processing", progress = 1f) }
        val mediaId = _state.value.video?.mediaId ?: return
        val final = if (status.status == "processing" || status.status == "uploading") awaitVideo(app.api, mediaId) else status
        setVideo {
            when (final.status) {
                "ready" -> it.copy(stage = "ready", error = null)
                "quarantined" -> it.copy(stage = "held", error = "This video is being held for a safety check, so it cannot be posted yet.")
                "rejected" -> it.copy(stage = "rejected", error = rejectionText(final.reason, app.me?.videoLimits))
                else -> it.copy(stage = "failed", error = "We could not process that video. Remove it and try again.")
            }
        }
    }

    private fun setVideo(change: (DraftVideo) -> DraftVideo) = _state.update { s -> s.copy(video = s.video?.let(change)) }

    fun removeVideo() {
        videoJob?.cancel()
        val mediaId = _state.value.video?.mediaId
        _state.update { it.copy(video = null) }
        // Not on a post yet, so the API may drop it; a failure only leaves it for the sweep.
        if (mediaId != null) app.scope.launch { runCatching { app.api.removeVideo(mediaId) } }
    }

    fun setGif(item: GifSearchItem) {
        uploads.values.forEach { it.cancel() }
        uploads.clear()
        removeVideo()
        _state.update {
            it.copy(
                gif = DraftGif(
                    provider = item.provider,
                    id = item.id,
                    previewUrl = item.fullUrl,
                    stillUrl = item.stillUrl,
                    width = item.width,
                    height = item.height,
                    description = item.title,
                ),
                images = emptyList(),
                video = null,
                poll = null,
                error = null,
            )
        }
    }

    fun setGifDescription(description: String) {
        _state.update { s -> s.copy(gif = s.gif?.copy(description = description.take(500))) }
    }

    fun removeGif() {
        _state.update { it.copy(gif = null) }
    }

    fun toggleSensitive() = _state.update { it.copy(sensitive = !it.sensitive) }

    /** Puts a poll on the post or takes it off. Its choices are kept, so putting it back loses nothing. */
    fun togglePoll() {
        _state.value.poll?.let { keptPoll = it }
        _state.update { it.copy(poll = if (it.poll == null) keptPoll ?: PollDraft() else null, gif = null) }
    }

    fun setPoll(change: (PollDraft) -> PollDraft) = _state.update { s -> s.copy(poll = s.poll?.let(change)) }

    fun setCommunity(community: CommunityRef?) = _state.update { it.copy(community = community, announce = false) }

    fun toggleAnnounce() = _state.update { it.copy(announce = !it.announce) }

    /** Whether notifying the chosen community's members is offered: to its moderators, for a new post there. */
    fun offersAnnounce(s: ComposeState): Boolean =
        route.replyTo == null && route.gist == null && route.story == null && route.edit == null && s.community?.slug in s.announcers

    /** How long until that community may notify its members again; null if it may now. */
    fun announceWait(s: ComposeState, now: Instant): String? = announcementWait(s.announcers[s.community?.slug], now)

    /** Whether this post will notify them. */
    fun announcing(s: ComposeState, now: Instant = Clock.System.now()): Boolean =
        s.announce && offersAnnounce(s) && announceWait(s, now) == null

    fun setAudience(audience: String) = _state.update { it.copy(audience = audience) }

    fun canPost(s: ComposeState): Boolean {
        val length = visibleLength(s.sent.first)
        if (s.posting || length > TEXT_MAX) return false
        // An edit needs something changed, and words unless something is attached.
        if (route.edit != null) return changes(route.edit, s) && (length > 0 || route.edit.hasMedia)
        // A Gist's replies are text only.
        if (route.gist != null) return length > 0
        if (s.images.any { !it.ready }) return false
        if (s.video != null) return s.video.ready
        val poll = s.poll
        if (poll != null) return length > 0 && poll.options.count { it.isNotBlank() } >= 2
        return length > 0 || s.images.isNotEmpty() || s.gif != null
    }

    fun post(onDone: () -> Unit) {
        val s = _state.value
        if (!canPost(s)) return
        if (route.edit != null) return save(route.edit, s, onDone)
        _state.update { it.copy(posting = true, error = null) }
        val (text, textLinks) = s.sent
        viewModelScope.launch {
            try {
                val created = if (route.gist != null) app.api.createGistReply(route.gist, text, route.replyTo?.id, textLinks) else app.api.createPost(
                    NewPost(
                        text = text,
                        textLinks = textLinks,
                        replyTo = route.replyTo?.id,
                        quote = route.quote?.id,
                        // An update goes in its story's community and starts with its reply setting.
                        community = if (route.story != null) null else s.community?.slug,
                        // A new post on a circle's screen goes into that circle; replies and updates stay where their conversation is.
                        circle = route.circle?.id?.takeIf { route.replyTo == null && route.story == null && route.quote == null },
                        images = s.images.mapNotNull { image -> image.mediaId?.let { it to "" } },
                        poll = s.poll?.let { poll -> NewPoll(poll.options.map { it.trim() }.filter { it.isNotEmpty() }, poll.multiple, poll.expiresIn) },
                        replyAudience = if (route.story != null) null else s.audience,
                        storyOf = route.story?.id,
                        video = s.video?.mediaId?.let { it to "" },
                        gif = s.gif?.let { NewGif(it.provider, it.id, it.description.trim()) },
                        sensitive = s.sensitive && offersMark(s, shownPreview(s)),
                        announce = announcing(s),
                    ),
                )
                app.emit(PostChange.Created(created.id, route.replyTo?.id))
                route.replyTo?.let { parent -> app.emit(PostChange.Updated(parent.copy(replyCount = parent.replyCount + 1))) }
                app.say(if (route.replyTo != null || route.gist != null) "Reply posted" else if (route.story != null) "Update posted" else "Posted")
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = when ((e as? ApiException)?.code) {
                    "announcement_too_soon" -> "This community has already notified its members today. Turn that off to post now."
                    "not_a_moderator" -> "Only this community’s moderators can notify its members. Turn that off to post."
                    "text_links_invalid" -> TEXT_LINKS_REFUSED
                    else -> circlePostRefusal((e as? ApiException)?.code) ?: reasonOf(e)
                }
                _state.update {
                    it.copy(posting = false, error = reason ?: "Your post did not go through. Check your connection and try again.")
                }
            }
        }
    }

    /** Saves the new words of the member's own post (web ADR 0059); every screen it is on shows them. */
    private fun save(post: Post, s: ComposeState, onDone: () -> Unit) {
        _state.update { it.copy(posting = true, error = null) }
        val (text, textLinks) = s.sent
        viewModelScope.launch {
            try {
                app.emit(PostChange.Edited(app.api.editPost(post.id, text, textLinks)))
                app.say("Your post has been edited")
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = editRefusal((e as? ApiException)?.code) ?: reasonOf(e)
                _state.update { it.copy(posting = false, error = reason ?: "Your change was not saved. Check your connection and try again.") }
            }
        }
    }
}

/** The links the author put behind words in this post, as the composer keeps them. */
internal val Post.wordLinks: List<TextLink> get() = links.filter { it.words }.map { TextLink(it.start, it.length, it.url) }

/** Whether anything is attached that an edit leaves as it was, so the post can do without words. */
internal val Post.hasMedia: Boolean get() = images.isNotEmpty() || video != null || gif != null

/** Whether the box now says something else than [post] does: other words, or another link behind them. */
internal fun changes(post: Post, s: ComposeState): Boolean {
    val (text, links) = s.sent
    return text != post.text || links.sortedBy { it.start } != post.wordLinks.sortedBy { it.start }
}

/** Until when the post can be edited, and how many edits are left: over the box, as on the web's page. */
internal fun editNote(post: Post, zone: TimeZone = TimeZone.currentSystemDefault()): String? {
    val edit = post.viewerEdit ?: return null
    val until = runCatching { Instant.parse(edit.until) }.getOrNull()?.toLocalDateTime(zone) ?: return null
    val left = if (edit.left == 1) "This is your last edit." else "You have ${edit.left} edits left."
    val stays = if (post.hasMedia) " Its pictures and video stay as you posted them." else ""
    return "You can edit this post until ${clock(until.hour, until.minute)}. $left$stays"
}

/** What to tell the author when the API refuses an edit, in the web's words; null for anything else. */
internal fun editRefusal(code: String?): String? = when (code) {
    "edit_time_over" -> "You can edit a post for 60 minutes after posting it. That time is over, so this change was not saved."
    "edits_used" -> "You have used all your edits on this post, so this change was not saved."
    "not_editable" -> "This post can’t be edited."
    "post_empty" -> "A post needs some words. To remove it, delete it."
    "not_in_circle" -> "You are no longer in this circle, so you can’t edit your post there."
    "text_links_invalid" -> TEXT_LINKS_REFUSED
    else -> null
}

/**
 * Writing a post, reply or quote. Full screen for a post or quote; a reply opens
 * it in a sheet over the page it was asked from ([ReplySheet]), which passes
 * [onClose] and hears through [onDraft] whether anything has been written yet.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ComposeScreen(route: Route.Compose, onClose: (() -> Unit)? = null, onDraft: (Boolean) -> Unit = {}) {
    val app = LocalApp.current
    val close: () -> Unit = onClose ?: { app.navigator.pop() }
    val me = app.me ?: return
    val viewModel = viewModel(key = "compose") { ComposeViewModel(app, route) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = HeyNaija.colors
    val focus = remember { FocusRequester() }
    val pick = rememberImagePicker { viewModel.addImages(it) }
    val pickVideo = rememberVideoPicker { viewModel.addVideo(it) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val reply = route.replyTo
    val gist = route.gist
    val editing = route.edit
    val length = visibleLength(state.sent.first)
    val now = rememberNow()
    val announcing = viewModel.announcing(state, now)
    // The field keeps the cursor, which the @mention suggestions need.
    var field by remember { mutableStateOf(TextFieldValue(state.text, route.draft?.let { TextRange(it.start, it.end) } ?: TextRange(state.text.length))) }
    val mentions by viewModel.mentions.collectAsStateWithLifecycle()
    val gifsMaster = me.has("giphyGifs")
    val gifKeys by app.gifs.keys.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (app.gifs.keys.value == null) app.gifs.refreshKeys() }
    val giphyEnabled = gifsMaster && me.has("gifSearchGiphy") && gifKeys?.containsKey("giphy") == true
    val klipyEnabled = gifsMaster && me.has("gifSearchKlipy") && gifKeys?.containsKey("klipy") == true
    var pickingGif by remember { mutableStateOf(false) }
    val dirty = state.text.isNotBlank() || state.images.isNotEmpty() || state.video != null || state.gif != null || state.poll != null
    LaunchedEffect(dirty) { onDraft(dirty) }
    fun edit(value: TextFieldValue) {
        val was = field.selection
        field = value
        viewModel.setText(value.text, was, value.selection)
        viewModel.suggest(if (value.selection.collapsed) mentionAt(value.text, value.selection.start) else null)
    }
    // The card the post will have, read by the server after a pause in typing.
    val previewAddress = viewModel.previewAddress(state)
    LaunchedEffect(previewAddress) { viewModel.findLinkPreview(previewAddress) }
    val found by viewModel.linkPreview.collectAsStateWithLifecycle()
    val linkPreview = found?.takeIf { previewAddress != null && it.written == previewAddress }
    // Once the card shows, its address is drawn short in the box, as it will be in the post.
    // Only one at a time: a second would leave the first short label to be posted as written.
    LaunchedEffect(linkPreview, field.text) {
        val written = linkPreview?.written ?: return@LaunchedEffect
        val text = field.text
        if (written !in text) return@LaunchedEffect
        state.short?.let { if (it.label in text) return@LaunchedEffect }
        val label = linkLabel(written)
        if (label == written) return@LaunchedEffect
        val (shortened, caret) = shorten(text, written, label, field.selection.start) ?: return@LaunchedEffect
        field = TextFieldValue(shortened, TextRange(caret))
        viewModel.setShortened(shortened, ShortLink(label, written))
    }
    val wordsFocus = remember { FocusRequester() }
    val linkFocus = remember { FocusRequester() }
    val panelOpen = state.linkPanel != null
    LaunchedEffect(panelOpen) {
        if (panelOpen) runCatching { if (state.linkPanel?.words.isNullOrEmpty()) wordsFocus.requestFocus() else linkFocus.requestFocus() }
    }
    fun addTheLink() {
        val (text, caret) = viewModel.addLink() ?: return
        field = TextFieldValue(text, TextRange(caret))
        runCatching { focus.requestFocus() }
    }
    // Closing keeps what was typed in the panel for next time, and goes back to the box.
    fun closeTheLinkPanel() {
        viewModel.closeLinkPanel()
        runCatching { focus.requestFocus() }
    }
    // Back closes the panel before it leaves the page. It leaves the keyboard down: on Android the
    // first Back put it away.
    BackHandler(enabled = panelOpen) { viewModel.closeLinkPanel() }
    // The short label and the links behind words, tinted in the box, as on the web.
    val linkTint = colors.accent.copy(alpha = 0.22f)
    val highlights = linkRanges(field.text, state.short, state.wordLinks)

    Column(Modifier.fillMaxSize().background(colors.bg).imePadding()) {
        TopBar(
            when {
                editing != null -> "Edit post"
                reply != null || gist != null -> "Reply"
                route.quote != null -> "Quote"
                route.story != null -> "Add update ${route.story.next}"
                else -> "New post"
            },
            onBack = close,
            backIcon = Icons.Close,
        )
        Column(
            Modifier
                .weight(1f)
                // A tap around what is written closes the Link panel, as a tap outside a menu closes it. A tap in
                // the box does not: choosing other words there moves where the link goes. The poll stays: it is
                // part of the post, and only its Remove or the Poll button takes it off.
                .then(if (panelOpen) Modifier.pointerInput(Unit) { detectTapGestures { closeTheLinkPanel() } } else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            if (reply != null) ReplyingTo(reply) else if (gist != null) ReplyingToGist() else route.story?.let { AddingTo(it) }
            editing?.let(::editNote)?.let { Text(it, Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted) }
            Row {
                Avatar(me.handle, me.avatar, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (reply == null && route.quote == null && gist == null && route.story == null && editing == null) {
                        // In a circle (ADR 0053 in the web repository) the post goes there, and nowhere else can be picked.
                        if (route.circle != null) CircleAudience(state, viewModel) else Audience(state, viewModel)
                    }
                    Box {
                        if (state.text.isEmpty()) {
                            Text(
                                when {
                                    editing != null -> "What does it say?"
                                    reply != null || gist != null -> "Write your reply"
                                    state.poll != null -> "Ask a question"
                                    route.story != null -> "What happened next?"
                                    route.circle != null -> circlePlaceholder(route.circle)
                                    else -> "What is on your mind?"
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize * 1.07f),
                                color = colors.faint,
                            )
                        }
                        BasicTextField(
                            field,
                            ::edit,
                            Modifier.fillMaxWidth().heightIn(min = 120.dp).focusRequester(focus),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = colors.ink,
                                fontSize = MaterialTheme.typography.bodyLarge.fontSize * 1.07f,
                                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.07f,
                            ),
                            cursorBrush = SolidColor(colors.accent),
                            visualTransformation = if (highlights.isEmpty()) VisualTransformation.None else tinted(highlights, linkTint),
                        )
                    }
                    linkPreview?.let { LinkCard(it.preview, Modifier.padding(top = 12.dp)) }
                    if (state.images.isNotEmpty()) Images(state.images, viewModel)
                    state.video?.let { VideoDraftCard(it, viewModel) }
                    state.gif?.let { GifDraftCard(it, viewModel) }
                    // As on X, the mark goes with pictures, video, GIFs and a link card with a picture, and is offered
                    // only once one is there. A Gist's replies take no mark.
                    if (gist == null && editing == null && me.composerOffersMark && offersMark(state, linkPreview?.preview)) {
                        SensitiveToggle(state.sensitive) { viewModel.toggleSensitive() }
                    }
                    if (viewModel.offersAnnounce(state)) {
                        AnnounceToggle(state.announce, viewModel.announceWait(state, now)) { viewModel.toggleAnnounce() }
                    }
                    state.linkPanel?.let { LinkPanelEditor(it, viewModel, wordsFocus, linkFocus, ::addTheLink, ::closeTheLinkPanel) }
                    state.poll?.let { PollEditor(it, viewModel) }
                    route.quote?.let { quoted ->
                        Spacer(Modifier.height(12.dp))
                        QuotedPostCard(quoted.asQuote())
                    }
                    if (editing != null) {
                        StaysAttached(editing)
                        Text(
                            "Everyone will see that this post was edited, and can read what it said before.",
                            Modifier.padding(top = 12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                    // Where it stays, for a post, a reply or an update in a circle.
                    val inCircle = when {
                        gist != null -> null
                        editing != null -> editing.circle?.let { it.name to CircleWriting.Post }
                        reply?.circle != null -> reply.circle.name to CircleWriting.Reply
                        route.story?.circle != null -> route.story.circle.name to CircleWriting.Update
                        route.circle != null && reply == null && route.story == null -> route.circle.name to CircleWriting.Post
                        else -> null
                    }
                    inCircle?.let { (name, what) ->
                        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Lock, null, Modifier.padding(top = 2.dp).size(14.dp), tint = colors.muted)
                            Spacer(Modifier.width(6.dp))
                            Text(circleComposerText(name, what), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        }
                    }
                    state.error?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.danger)
                    }
                }
            }
        }
        if (mentions.isNotEmpty()) {
            MentionRow(mentions) { handle ->
                val (text, cursor) = insertMention(field.text, field.selection.start, handle)
                edit(TextFieldValue(text, TextRange(cursor)))
                viewModel.suggest(null)
            }
        }
        HorizontalDivider(color = colors.line)
        // The rail: it rides on top of the keyboard (imePadding above) and rests at the foot of the screen without
        // it. What to attach on the left; how much room is left, and Post, on the right, under the thumb.
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A Gist's replies are text only, as on the web; an edit changes only the words.
            if (gist == null && editing == null) ToolButton(Icons.Image, "Add pictures", enabled = state.images.size < IMAGES_MAX && state.poll == null && state.video == null && state.gif == null) {
                pick(IMAGES_MAX - state.images.size)
            }
            // One video, not in replies, and only while video is open to this member (ADR 0019).
            if (reply == null && gist == null && editing == null && me.videoLimits != null && me.has("videoPosts")) {
                ToolButton(Icons.Video, "Add a video", enabled = state.images.isEmpty() && state.poll == null && state.video == null && state.gif == null) { pickVideo() }
            }
            if (gist == null && editing == null && (giphyEnabled || klipyEnabled)) {
                GifToolButton(
                    enabled = state.images.isEmpty() && state.video == null && state.poll == null && state.gif == null,
                    onClick = { pickingGif = true },
                )
            }
            if (reply == null && route.quote == null && gist == null && editing == null && me.has("polls")) {
                ToolButton(Icons.Vote, if (state.poll == null) "Add a poll" else "Remove the poll", enabled = state.images.isEmpty() && state.video == null && state.gif == null, active = state.poll != null) {
                    viewModel.togglePoll()
                }
            }
            // Every reply takes links behind words, a Gist's too, as on the web.
            ToolButton(Icons.Link, if (panelOpen) "Close the link panel" else "Add a link", enabled = !state.posting, active = panelOpen) {
                if (panelOpen) {
                    closeTheLinkPanel()
                } else {
                    viewModel.openLinkPanel(field.selection.start, field.selection.end)
                }
            }
            Spacer(Modifier.weight(1f))
            val left = TEXT_MAX - length
            if (left < 100) {
                Text(
                    "$left",
                    Modifier.padding(end = 12.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (left < 0) colors.danger else colors.muted,
                )
            }
            PrimaryButton(
                if (editing != null) "Save" else if (reply != null || gist != null) "Reply" else if (announcing) "Post and notify" else "Post",
                { viewModel.post(close) },
                enabled = viewModel.canPost(state),
                busy = state.posting,
            )
        }
    }
    if (pickingGif) {
        Floating {
            GifPickerSheet(
                giphyEnabled = giphyEnabled,
                klipyEnabled = klipyEnabled,
                onPick = viewModel::setGif,
                onDismiss = { pickingGif = false },
            )
        }
    }
}

/** What a post being edited carries and keeps: its pictures, video, GIF, or the post it quotes. To look at only. */
@Composable
private fun StaysAttached(post: Post) {
    val shape = Modifier.padding(top = 12.dp)
    if (post.images.isNotEmpty() || post.video != null) {
        Row(shape.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (image in post.images) {
                AsyncImage(
                    model = mediaUrl(image.src, if (image.animated) "still" else "640"),
                    contentDescription = image.alt.ifBlank { "Picture" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(96.dp).clip(Radii.control).background(HeyNaija.colors.line),
                )
            }
            post.video?.let { video ->
                AsyncImage(
                    model = mediaFile(video.posterUrl),
                    contentDescription = video.description.ifBlank { "Video" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(96.dp).clip(Radii.control).background(HeyNaija.colors.line),
                )
            }
        }
    }
    post.gif?.let { QuotedGifThumb(it, shape) }
    post.quote?.let { QuotedPostCard(it, shape) }
}

/** People to mention, in a row above the toolbar. */
@Composable
private fun MentionRow(members: List<MemberSummary>, onPick: (String) -> Unit) {
    val colors = HeyNaija.colors
    HorizontalDivider(color = colors.line)
    LazyRow(
        Modifier.fillMaxWidth().background(colors.surface),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(members, key = { it.handle }) { member ->
            Row(
                Modifier.clip(Radii.control).border(1.dp, colors.line, Radii.control).clickable { onPick(member.handle) }.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(member.handle, member.avatar, 24.dp)
                Spacer(Modifier.width(8.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(member.displayName ?: "@${member.handle}", style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 1)
                        if (member.founder) {
                            Spacer(Modifier.width(6.dp))
                            FounderBadge(size = 14.dp, plain = true)
                        }
                    }
                    if (member.displayName != null) Text("@${member.handle}", style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1)
                }
            }
        }
    }
}

internal fun Post.asQuote() = QuotedPost(
    id = id,
    authorHandle = authorHandle,
    authorName = authorName,
    authorAvatar = authorAvatar,
    authorFounder = authorFounder,
    text = text,
    images = images,
    gif = gif,
    coverMedia = coverMedia,
    createdAt = createdAt,
    editedAt = editedAt,
)

@Composable
private fun ReplyingToGist() {
    Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Live, null, Modifier.size(18.dp), tint = HeyNaija.colors.accentStrong)
        Spacer(Modifier.width(8.dp))
        Text("Replying to this Gist", style = MaterialTheme.typography.labelLarge, color = HeyNaija.colors.accentStrong)
    }
}

/** Above an update: the story it goes at the end of, as a reply shows what it answers. */
@Composable
private fun AddingTo(story: StoryDraft) {
    val colors = HeyNaija.colors
    val start = story.start?.takeIf { !it.unavailable }
    Column(Modifier.padding(bottom = 14.dp)) {
        if (start != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(start.authorHandle ?: "", start.authorAvatar, 24.dp)
                Spacer(Modifier.width(8.dp))
                Text(start.authorName ?: "@${start.authorHandle}", style = MaterialTheme.typography.labelLarge, color = colors.ink)
            }
            if (start.text.isNotBlank()) {
                Text(
                    start.text,
                    Modifier.padding(start = 32.dp, top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(Modifier.padding(start = if (start != null) 32.dp else 0.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Story, null, Modifier.size(14.dp), tint = colors.accentStrong)
            Spacer(Modifier.width(4.dp))
            Text(
                if (story.next == 1) "Update 1: this post becomes a story" else "Update ${story.next} of your story",
                style = MaterialTheme.typography.labelSmall,
                color = colors.accentStrong,
            )
        }
    }
}

@Composable
private fun ReplyingTo(post: Post) {
    val colors = HeyNaija.colors
    Column(Modifier.padding(bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(post.authorHandle, post.authorAvatar, 24.dp)
            Spacer(Modifier.width(8.dp))
            Text(post.authorName ?: "@${post.authorHandle}", style = MaterialTheme.typography.labelLarge, color = colors.ink)
        }
        if (post.text.isNotBlank()) {
            Text(
                post.text,
                Modifier.padding(start = 32.dp, top = 2.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "Replying to @${post.authorHandle}",
            Modifier.padding(start = 32.dp, top = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            color = colors.accentStrong,
        )
    }
}

/** Where it goes (everyone, or a community) and who may reply. */
@Composable
private fun Audience(state: ComposeState, viewModel: ComposeViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    var where by remember { mutableStateOf(false) }
    var who by remember { mutableStateOf(false) }
    Row(Modifier.padding(bottom = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            Pill(state.community?.name ?: "Everyone") { where = true }
            DropdownMenu(where, onDismissRequest = { where = false }) {
                DropdownMenuItem(text = { Text("Everyone") }, onClick = { where = false; viewModel.setCommunity(null) })
                for (community in state.joined) {
                    DropdownMenuItem(text = { Text(community.name) }, onClick = { where = false; viewModel.setCommunity(community) })
                }
                if (state.joined.isEmpty()) {
                    DropdownMenuItem(text = { Text("Join a community to post in it", color = colors.muted) }, onClick = { where = false }, enabled = false)
                }
            }
        }
        if (app.me?.has("replyControls") == true) {
            Box {
                Pill(AUDIENCES.first { it.first == state.audience }.second) { who = true }
                DropdownMenu(who, onDismissRequest = { who = false }) {
                    for ((key, label) in AUDIENCES) {
                        DropdownMenuItem(text = { Text(label) }, onClick = { who = false; viewModel.setAudience(key) })
                    }
                }
            }
        }
    }
}

/** A post in a circle: the circle in place of Everyone and the communities, and who may reply. */
@Composable
private fun CircleAudience(state: ComposeState, viewModel: ComposeViewModel) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    var who by remember { mutableStateOf(false) }
    Row(Modifier.padding(bottom = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.clip(Radii.control).border(1.dp, colors.lineStrong, Radii.control).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Lock, null, Modifier.size(14.dp), tint = colors.accentStrong)
            Spacer(Modifier.width(4.dp))
            Text("This circle", style = MaterialTheme.typography.labelMedium, color = colors.accentStrong)
        }
        if (app.me?.has("replyControls") == true) {
            Box {
                Pill(AUDIENCES.first { it.first == state.audience }.second) { who = true }
                DropdownMenu(who, onDismissRequest = { who = false }) {
                    for ((key, label) in AUDIENCES) {
                        DropdownMenuItem(text = { Text(label) }, onClick = { who = false; viewModel.setAudience(key) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit) {
    val colors = HeyNaija.colors
    Row(
        Modifier.clip(Radii.control).border(1.dp, colors.lineStrong, Radii.control).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.accentStrong)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Chevron, null, Modifier.size(14.dp), tint = colors.accentStrong)
    }
}

@Composable
private fun Images(images: List<DraftImage>, viewModel: ComposeViewModel) {
    val colors = HeyNaija.colors
    val reducedMotion = rememberReducedMotion()
    Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (image in images) {
            Box(Modifier.size(110.dp).clip(Radii.control).background(colors.panel).border(1.dp, colors.line, Radii.control)) {
                val bytes = image.picked.bytes
                AsyncImage(if (reducedMotion) stillOf(bytes) else bytes, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                when {
                    image.failed != null -> Box(
                        Modifier.matchParentSize().background(Color(0xB3070D0B)).clickable { viewModel.retry(image) }.padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(image.failed, style = MaterialTheme.typography.labelMedium, color = Color(0xFFEEF4F0)) }
                    !image.ready -> Box(Modifier.matchParentSize().background(Color(0x66070D0B)), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = Color(0xFFEEF4F0))
                    }
                }
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape).background(Color(0xD9070D0B)).clickable { viewModel.removeImage(image) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Close, "Remove picture", Modifier.size(14.dp), tint = Color(0xFFEEF4F0)) }
            }
        }
    }
}

@Composable
private fun GifDraftCard(gif: DraftGif, viewModel: ComposeViewModel) {
    val colors = HeyNaija.colors
    val reducedMotion = rememberReducedMotion()
    val ratio = (gif.width.toFloat() / gif.height.toFloat()).coerceIn(0.75f, 2f)
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .widthIn(max = 260.dp * ratio)
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(Radii.control)
                .background(colors.panel)
                .border(1.dp, colors.line, Radii.control),
        ) {
            AsyncImage(
                model = if (reducedMotion) stillOf(gif.stillUrl) else gif.previewUrl,
                contentDescription = gif.description.ifBlank { "Selected GIF" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Text(
                "GIF via ${if (gif.provider == "klipy") "KLIPY" else "GIPHY"}",
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(colors.scrim)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onScrim,
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.scrimStrong)
                    .clickable { viewModel.removeGif() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Close, "Remove GIF", Modifier.size(16.dp), tint = colors.onScrim)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(Radii.control)
                .background(colors.panel)
                .border(1.dp, colors.line, Radii.control)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            if (gif.description.isEmpty()) {
                Text("Describe this GIF (optional)", style = MaterialTheme.typography.bodySmall, color = colors.faint)
            }
            BasicTextField(
                value = gif.description,
                onValueChange = viewModel::setGifDescription,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GifToolButton(enabled: Boolean, onClick: () -> Unit) {
    val colors = HeyNaija.colors
    Box(
        Modifier
            .clip(Radii.control)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "GIF",
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) colors.accentStrong else colors.faint,
        )
    }
}

@Composable
private fun VideoDraftCard(video: DraftVideo, viewModel: ComposeViewModel) {
    val colors = HeyNaija.colors
    val ratio = if (video.picked.width > 0 && video.picked.height > 0) (video.picked.width.toFloat() / video.picked.height).coerceIn(0.75f, 16f / 9f) else 16f / 9f
    Column(Modifier.padding(top = 12.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(Radii.control).background(Color.Black).border(1.dp, colors.line, Radii.control)) {
            video.picked.thumbnail?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Color(0xD9070D0B)).clickable { viewModel.removeVideo() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Close, "Remove video", Modifier.size(16.dp), tint = Color(0xFFEEF4F0)) }
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xB3070D0B)).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (video.stage == "uploading" || video.stage == "processing") {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFFEEF4F0))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when (video.stage) {
                        "uploading" -> "Uploading ${(video.progress * 100).toInt()}%"
                        "processing" -> "Getting it ready to play. You can keep writing."
                        "ready" -> "Ready" + (video.picked.durationMs?.let { " · ${ng.heynaija.app.ui.clipLength(it)}" } ?: "")
                        else -> "Not ready"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFEEF4F0),
                )
            }
        }
        video.error?.let {
            Text(it, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = colors.danger)
        }
        if (video.canRetry) {
            Text(
                "Continue the upload",
                Modifier.padding(top = 4.dp).clickable { viewModel.retryVideo() }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = colors.accentStrong,
            )
        }
    }
}

/** [ranges] of the text with [tint] behind them: where the box's text has a link. The text itself is unchanged. */
private fun tinted(ranges: List<IntRange>, tint: Color) = VisualTransformation { text ->
    val marked = AnnotatedString.Builder(text).apply {
        for (range in ranges) if (range.first >= 0 && range.last < text.length) addStyle(SpanStyle(background = tint), range.first, range.last + 1)
    }.toAnnotatedString()
    TransformedText(marked, OffsetMapping.Identity)
}

/**
 * The Link button's panel, in the poll's frame, as on the web: **Words** (filled in
 * from the words selected in the box) and **Link**, with Add. With words, they become
 * the link; without, the address goes into the text as written.
 */
@Composable
private fun LinkPanelEditor(
    panel: LinkPanel,
    viewModel: ComposeViewModel,
    wordsFocus: FocusRequester,
    linkFocus: FocusRequester,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = HeyNaija.colors
    Column(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(Radii.card)
            .border(1.dp, colors.lineStrong, Radii.card)
            // A tap on the panel's own labels is not a tap outside it.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 4.dp),
    ) {
        PanelHeader("Add a link", "Close", "Close the link panel", onClose)
        Text("Words", style = MaterialTheme.typography.labelMedium, color = colors.ink)
        Spacer(Modifier.height(6.dp))
        PanelField(
            panel.words,
            "this article (optional)",
            Modifier.fillMaxWidth().focusRequester(wordsFocus),
            // Link words usually sit mid-sentence ("read this article"), so no capital is forced.
            KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Next),
            KeyboardActions(onNext = { runCatching { linkFocus.requestFocus() } }),
        ) { words -> if (words.length <= LINK_WORDS_MAX) viewModel.setLinkPanel { it.copy(words = words) } }
        Spacer(Modifier.height(10.dp))
        Text("Link", style = MaterialTheme.typography.labelMedium, color = colors.ink)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PanelField(
                panel.link,
                "https://",
                Modifier.weight(1f).focusRequester(linkFocus),
                KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                // The keyboard's Done adds the link rather than sending the post.
                KeyboardActions(onDone = { onAdd() }),
            ) { link -> viewModel.setLinkPanel { it.copy(link = link) } }
            Spacer(Modifier.width(8.dp))
            PrimaryButton("Add", onAdd, enabled = panel.link.isNotBlank())
        }
        Text(
            "With words, they become the link. Without, the address goes in as written.",
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )
        panel.error?.let {
            Text(it, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, color = colors.danger)
        }
    }
}

/** One line to type in, framed as a poll's choices are. */
@Composable
private fun PanelField(value: String, placeholder: String, modifier: Modifier, keyboard: KeyboardOptions, actions: KeyboardActions, onChange: (String) -> Unit) {
    val colors = HeyNaija.colors
    Box(modifier.clip(Radii.control).border(1.dp, colors.line, Radii.control).background(colors.surface).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.faint)
        BasicTextField(
            value,
            onChange,
            Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
            keyboardOptions = keyboard,
            keyboardActions = actions,
            cursorBrush = SolidColor(colors.accent),
        )
    }
}

@Composable
private fun PollEditor(poll: PollDraft, viewModel: ComposeViewModel) {
    val colors = HeyNaija.colors
    var length by remember { mutableStateOf(false) }
    Column(
        Modifier.padding(top = 12.dp).fillMaxWidth().clip(Radii.card).border(1.dp, colors.lineStrong, Radii.card)
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Its choices are kept: the Poll button puts it back as it was.
        PanelHeader("Poll", "Remove", "Remove the poll") { viewModel.togglePoll() }
        poll.options.forEachIndexed { index, option ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.weight(1f).clip(Radii.control).border(1.dp, colors.line, Radii.control).background(colors.surface).padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (option.isEmpty()) Text("Choice ${index + 1}", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                    BasicTextField(
                        option,
                        { text -> if (text.length <= POLL_OPTION_MAX) viewModel.setPoll { p -> p.copy(options = p.options.toMutableList().also { it[index] = text }) } },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                    )
                }
                if (poll.options.size > 2) {
                    Icon(
                        Icons.Close,
                        "Remove choice",
                        Modifier.padding(start = 8.dp).size(20.dp).clickable { viewModel.setPoll { p -> p.copy(options = p.options.filterIndexed { i, _ -> i != index }) } },
                        tint = colors.muted,
                    )
                }
            }
        }
        if (poll.options.size < POLL_OPTIONS_MAX) {
            Text(
                "Add a choice",
                Modifier.clickable { viewModel.setPoll { it.copy(options = it.options + "") } }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = colors.accentStrong,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("More than one answer", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            Switch(
                poll.multiple,
                { on -> viewModel.setPoll { it.copy(multiple = on) } },
                colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = colors.accentInk),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Open for", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            Box {
                Pill(POLL_LENGTHS.first { it.first == poll.expiresIn }.second) { length = true }
                DropdownMenu(length, onDismissRequest = { length = false }) {
                    for ((key, label) in POLL_LENGTHS) {
                        DropdownMenuItem(text = { Text(label) }, onClick = { length = false; viewModel.setPoll { it.copy(expiresIn = key) } })
                    }
                }
            }
        }
    }
}

/**
 * Notifying every member of the community (ADR 0029), for its moderators: the
 * same quiet switch, with what it does said under it once it is on. [wait] is
 * how long until the community may do it again, when today's has gone.
 */
@Composable
private fun AnnounceToggle(on: Boolean, wait: String?, onToggle: () -> Unit) {
    val colors = HeyNaija.colors
    val active = on && wait == null
    val tint = if (active) colors.accentStrong else colors.muted
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .border(1.dp, if (active) colors.accent.copy(alpha = 0.35f) else colors.line, androidx.compose.foundation.shape.CircleShape)
            .background(if (active) colors.accentSoft else Color.Transparent)
            .clickable(enabled = wait == null, onClickLabel = if (active) "Do not notify all members" else "Notify all members", onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Megaphone, null, Modifier.size(15.dp), tint = tint)
        Spacer(Modifier.width(6.dp))
        Text(
            if (wait != null) "Members notified today · again $wait" else if (active) "Notifying all members" else "Notify all members",
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
    if (active) {
        Spacer(Modifier.height(6.dp))
        Text(
            "Every member of this community will be notified. A community can do this once a day.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
        )
    }
}

/** Marking what is attached as sensitive (ADR 0020): one small, quiet switch under it, as on the web. */
@Composable
private fun SensitiveToggle(on: Boolean, onToggle: () -> Unit) {
    val colors = HeyNaija.colors
    val tint = if (on) colors.accentStrong else colors.muted
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .border(1.dp, if (on) colors.accent.copy(alpha = 0.35f) else colors.line, androidx.compose.foundation.shape.CircleShape)
            .background(if (on) colors.accentSoft else Color.Transparent)
            .clickable(onClickLabel = if (on) "Unmark as sensitive" else "Mark as sensitive", onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Sensitive, null, Modifier.size(15.dp), tint = tint)
        Spacer(Modifier.width(6.dp))
        Text(if (on) "Marked sensitive" else "Mark as sensitive", style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

/**
 * A button in the rail. [active] (the poll or the Link panel is open) fills it and edges it
 * in green, as the composer's other switches are, so it is told apart by more than a shade
 * of green (WCAG 1.4.1).
 */
@Composable
private fun ToolButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val colors = HeyNaija.colors
    Box(
        Modifier.size(44.dp).clip(Radii.control).clickable(enabled = enabled, onClick = onClick, onClickLabel = label),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .then(if (active) Modifier.clip(Radii.control).background(colors.accentSoft).border(1.dp, colors.accent, Radii.control) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, Modifier.size(22.dp), tint = when {
                !enabled -> colors.faint
                active -> colors.accentStrong
                else -> colors.accent
            })
        }
    }
}

/** A panel's name, with the way to put it away on the right. */
@Composable
private fun PanelHeader(title: String, action: String, actionLabel: String, onAction: () -> Unit) {
    val colors = HeyNaija.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.ink)
        Box(
            Modifier
                .offset(x = 8.dp)
                .heightIn(min = 40.dp)
                .clip(Radii.control)
                .clickable(onClickLabel = actionLabel, onClick = onAction)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(action, style = MaterialTheme.typography.labelLarge, color = colors.accentStrong)
        }
    }
}

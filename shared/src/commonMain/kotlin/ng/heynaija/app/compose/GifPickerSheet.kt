package ng.heynaija.app.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.media.GifSearchItem
import ng.heynaija.app.media.GifSearchPage
import ng.heynaija.app.platform.rememberReducedMotion
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.stillOf

enum class GifProvider(val id: String, val label: String, val placeholder: String) {
    GIPHY("giphy", "GIPHY", "Search GIPHY"),
    KLIPY("klipy", "KLIPY", "Search KLIPY"),
}

/** The words searched for, and which time: searching the same words again is a new search. */
private data class GifSearch(val words: String, val run: Int)

/**
 * One tab's results. They stay while the sheet is open, so swiping back to a tab finds its
 * GIFs where they were left. [search] is the search they answer; a tab whose results answer
 * an older one searches again when it next shows.
 */
@Stable
private class GifResults {
    var search by mutableStateOf<GifSearch?>(null)
    var items by mutableStateOf<List<GifSearchItem>>(emptyList())
    var loadingMore by mutableStateOf(false)
    var hasMore by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var grid by mutableStateOf(LazyGridState())
    /** GIPHY's offset, or KLIPY's next page. */
    var cursor = 0
    var moreJob: Job? = null
    /** Counts this tab's searches, so an answer to an older one is dropped. */
    var run = 0
    /** The search on its way, so showing the tab again while it loads does not search twice. */
    var loading: GifSearch? = null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GifPickerSheet(
    giphyEnabled: Boolean,
    klipyEnabled: Boolean,
    onPick: (GifSearchItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val reducedMotion = rememberReducedMotion()
    val providers = remember(giphyEnabled, klipyEnabled) {
        buildList {
            if (giphyEnabled) add(GifProvider.GIPHY)
            if (klipyEnabled) add(GifProvider.KLIPY)
        }
    }
    if (providers.isEmpty()) return

    var query by remember { mutableStateOf("") }
    var searchRun by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf(GifSearch("", 0)) }
    val results = remember(providers) { providers.associateWith { GifResults() } }
    val pagerState = rememberPagerState { providers.size }
    val shown = providers[pagerState.currentPage.coerceIn(providers.indices)]

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    fun submit(words: String) {
        search = GifSearch(words, ++searchRun)
    }

    suspend fun fetch(provider: GifProvider, words: String, cursor: Int): GifSearchPage = when (provider) {
        GifProvider.GIPHY -> app.gifs.searchGiphy(words, offset = cursor)
        GifProvider.KLIPY -> app.gifs.searchKlipy(words, page = cursor)
    }

    /**
     * Searches [provider]'s tab from the start for [wanted]. Asked for when the tab shows, so a tab
     * never swiped to costs nothing; it carries on if the tab is swiped away before the answer comes.
     */
    suspend fun load(provider: GifProvider, tab: GifResults, wanted: GifSearch) {
        val run = ++tab.run
        tab.loading = wanted
        tab.moreJob?.cancel()
        tab.moreJob = null
        tab.loadingMore = false
        // Answering no search while this one loads, so the tab shows it is loading.
        tab.search = null
        tab.error = null
        tab.items = emptyList()
        tab.hasMore = false
        // A new grid for each search, so its results open at the top.
        tab.grid = LazyGridState()
        try {
            val first = if (provider == GifProvider.KLIPY) 1 else 0
            val page = fetch(provider, wanted.words, first)
            if (run != tab.run) return
            tab.items = page.items.distinctBy { it.id }
            tab.hasMore = page.hasMore
            tab.cursor = if (provider == GifProvider.KLIPY) 2 else page.items.size
        } catch (e: CancellationException) {
            // The sheet closed.
            throw e
        } catch (_: Exception) {
            if (run != tab.run) return
            tab.error = "Could not load GIFs from ${provider.label}. Check your connection and try again."
        } finally {
            if (run == tab.run) tab.loading = null
        }
        tab.search = wanted
    }

    fun loadMore(provider: GifProvider, tab: GifResults) {
        val wanted = tab.search ?: return
        if (tab.search != search || tab.loadingMore || !tab.hasMore) return
        val cursor = tab.cursor
        tab.moreJob = scope.launch {
            tab.loadingMore = true
            try {
                val page = fetch(provider, wanted.words, cursor)
                if (tab.search != wanted) return@launch
                val known = tab.items.asSequence().map { it.id }.toSet()
                val fresh = page.items.distinctBy { it.id }.filterNot { it.id in known }
                tab.items = tab.items + fresh
                tab.hasMore = page.hasMore && fresh.isNotEmpty()
                tab.cursor = if (provider == GifProvider.KLIPY) cursor + 1 else cursor + page.items.size
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The GIFs already there stay if the next lot fails.
            } finally {
                if (tab.search == wanted) tab.loadingMore = false
            }
        }
    }

    fun showTab(index: Int) {
        scope.launch {
            if (reducedMotion) pagerState.scrollToPage(index) else pagerState.animateScrollToPage(index)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.bg,
        contentColor = colors.ink,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .navigationBarsPadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 14.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Back, "Close GIF picker", Modifier.size(22.dp), tint = colors.ink)
                }
                Icon(Icons.Search, null, Modifier.size(18.dp), tint = colors.muted)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(shown.placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboard?.hide()
                                submit(query.trim())
                            },
                        ),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = {
                        query = ""
                        if (search.words.isNotEmpty()) submit("")
                    }) {
                        Icon(Icons.Close, "Clear search", Modifier.size(18.dp), tint = colors.muted)
                    }
                }
            }

            if (providers.size > 1) GifTabs(providers, pagerState, ::showTab)

            HorizontalDivider(color = colors.line)
            // Swipe between the tabs, as between Home's feeds. Each keeps its own results:
            // KLIPY asks that its GIFs are never mixed with another provider's.
            HorizontalPager(
                state = pagerState,
                key = { providers[it].id },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                val provider = providers[page]
                val tab = results.getValue(provider)
                LaunchedEffect(search) {
                    if (tab.search != search && tab.loading != search) scope.launch { load(provider, tab, search) }
                }
                GifGrid(
                    provider = provider,
                    tab = tab,
                    current = tab.search == search,
                    searched = search.words,
                    reducedMotion = reducedMotion,
                    onPick = { item ->
                        onPick(item)
                        onDismiss()
                    },
                    onMore = { loadMore(provider, tab) },
                    onRetry = { scope.launch { load(provider, tab, search) } },
                )
            }
        }
    }
}

/** One tab for each provider, its mark sliding under them as the pages are swiped. */
@Composable
private fun GifTabs(providers: List<GifProvider>, pagerState: PagerState, onSelect: (Int) -> Unit) {
    val colors = HeyNaija.colors
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup()
            .drawBehind {
                val slot = size.width / providers.size
                val at = pagerState.currentPage + pagerState.currentPageOffsetFraction
                val h = 2.dp.toPx()
                val start = if (layoutDirection == LayoutDirection.Rtl) size.width - slot * (at + 1) else slot * at
                drawRect(colors.accent, Offset(start, size.height - h), Size(slot, h))
            },
    ) {
        providers.forEachIndexed { index, tab ->
            val selected = pagerState.targetPage == index
            Box(
                Modifier
                    .weight(1f)
                    .selectable(selected = selected, role = Role.Tab) { onSelect(index) }
                    .padding(top = 6.dp, bottom = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tab.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.ink else colors.muted,
                )
            }
        }
    }
}

@Composable
private fun GifGrid(
    provider: GifProvider,
    tab: GifResults,
    current: Boolean,
    searched: String,
    reducedMotion: Boolean,
    onPick: (GifSearchItem) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = HeyNaija.colors
    when {
        // Not searched yet, or still showing an older search's GIFs: wait for this one's.
        !current -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp, color = colors.accent)
            }
        }
        tab.error != null -> {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(tab.error!!, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                Spacer(Modifier.height(12.dp))
                SecondaryButton("Try again", onClick = onRetry)
            }
        }
        tab.items.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (searched.isBlank()) "No GIFs right now." else "No GIFs match \"$searched\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        }
        else -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = tab.grid,
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(tab.items, key = { "${it.provider}:${it.id}" }) { item ->
                    val ratio = (item.width.toFloat() / item.height.toFloat()).coerceIn(0.6f, 1.8f)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .clip(Radii.control)
                            .background(colors.panel)
                            .alpha(if (item.canPost) 1f else 0.45f)
                            .clickable(enabled = item.canPost) { onPick(item) },
                    ) {
                        AsyncImage(
                            model = if (reducedMotion) stillOf(item.stillUrl) else item.previewUrl,
                            contentDescription = item.title.ifBlank { "GIF" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (tab.loadingMore) {
                    item(span = { GridItemSpan(2) }) {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = colors.accent)
                        }
                    }
                } else if (tab.hasMore) {
                    item(span = { GridItemSpan(2) }) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            SecondaryButton("More", onClick = onMore)
                        }
                    }
                }
                item(span = { GridItemSpan(2) }) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Powered by ${provider.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }
            }
        }
    }
}

package ng.heynaija.app.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.media.GifSearchItem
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

    var provider by remember(providers) { mutableStateOf(providers.first()) }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<GifSearchItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var pageOrOffset by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableStateOf(0) }
    var searchRun by remember { mutableStateOf(0) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // A new one for each search, so its results open at the top. Scrolling the old one
    // there would wait for the grid, which is not drawn until the results are in.
    val gridState = remember(provider, submittedQuery, retryTick) { LazyGridState() }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(provider, submittedQuery, retryTick) {
        loadMoreJob?.cancel()
        loadMoreJob = null
        val run = ++searchRun
        loading = true
        loadingMore = false
        error = null
        items = emptyList()
        hasMore = false
        pageOrOffset = if (provider == GifProvider.KLIPY) 1 else 0
        try {
            val result = when (provider) {
                GifProvider.GIPHY -> app.gifs.searchGiphy(submittedQuery, offset = 0)
                GifProvider.KLIPY -> app.gifs.searchKlipy(submittedQuery, page = 1)
            }
            if (run != searchRun) return@LaunchedEffect
            items = result.items.distinctBy { it.id }
            hasMore = result.hasMore
            pageOrOffset = if (provider == GifProvider.KLIPY) 2 else result.items.size
            loading = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (run != searchRun) return@LaunchedEffect
            error = "Could not load GIFs from ${provider.label}. Check your connection and try again."
            loading = false
        }
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        val run = searchRun
        val activeProvider = provider
        val activeQuery = submittedQuery
        val nextCursor = pageOrOffset
        loadMoreJob = scope.launch {
            loadingMore = true
            try {
                val result = when (activeProvider) {
                    GifProvider.GIPHY -> app.gifs.searchGiphy(activeQuery, offset = nextCursor)
                    GifProvider.KLIPY -> app.gifs.searchKlipy(activeQuery, page = nextCursor)
                }
                if (run != searchRun) return@launch
                val existingIds = items.asSequence().map { it.id }.toSet()
                val fresh = result.items.distinctBy { it.id }.filterNot { it.id in existingIds }
                items = items + fresh
                hasMore = result.hasMore && fresh.isNotEmpty()
                pageOrOffset = if (activeProvider == GifProvider.KLIPY) nextCursor + 1 else nextCursor + result.items.size
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep existing results visible if pagination fails.
            } finally {
                if (run == searchRun) loadingMore = false
            }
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
                        Text(provider.placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboard?.hide()
                                val next = query.trim()
                                if (next == submittedQuery) retryTick++ else submittedQuery = next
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
                        if (submittedQuery.isNotEmpty()) submittedQuery = ""
                    }) {
                        Icon(Icons.Close, "Clear search", Modifier.size(18.dp), tint = colors.muted)
                    }
                }
            }

            if (providers.size > 1) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    for (tab in providers) {
                        val selected = tab == provider
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable { provider = tab }
                                .padding(top = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) colors.ink else colors.muted,
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(if (selected) colors.accent else colors.bg),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = colors.line)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp, color = colors.accent)
                        }
                    }
                    error != null -> {
                        Column(
                            Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(error!!, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                            Spacer(Modifier.height(12.dp))
                            SecondaryButton("Try again", onClick = { retryTick++ })
                        }
                    }
                    items.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (submittedQuery.isBlank()) "No GIFs right now." else "No GIFs match \"$submittedQuery\".",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            state = gridState,
                            contentPadding = PaddingValues(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(items, key = { "${it.provider}:${it.id}" }) { item ->
                                val ratio = (item.width.toFloat() / item.height.toFloat()).coerceIn(0.6f, 1.8f)
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(ratio)
                                        .clip(Radii.control)
                                        .background(colors.panel)
                                        .alpha(if (item.canPost) 1f else 0.45f)
                                        .clickable(enabled = item.canPost) {
                                            onPick(item)
                                            onDismiss()
                                        },
                                ) {
                                    AsyncImage(
                                        model = if (reducedMotion) stillOf(item.stillUrl) else item.previewUrl,
                                        contentDescription = item.title.ifBlank { "GIF" },
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            if (loadingMore) {
                                item(span = { GridItemSpan(2) }) {
                                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = colors.accent)
                                    }
                                }
                            } else if (hasMore) {
                                item(span = { GridItemSpan(2) }) {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                        SecondaryButton("More", onClick = ::loadMore)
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
        }
    }
}

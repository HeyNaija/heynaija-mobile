package ng.heynaija.app.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.PostVersion
import ng.heynaija.app.platform.LocalTabBarClearance
import ng.heynaija.app.posts.ListGutter
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.Loading
import ng.heynaija.app.ui.PostText
import ng.heynaija.app.ui.Problem
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.ui.postedAt

// A post's Edit history (the web's /p/<id>/history, ADR 0059): what it says now, and
// what it said before each edit, for anyone who can read the post.

data class EditHistoryState(
    /** What it says now first, then what it said before, newest first. */
    val versions: List<PostVersion>? = null,
    val failed: Boolean = false,
    /** The post is gone, or this reader can't see it. */
    val missing: Boolean = false,
)

class EditHistoryViewModel(private val read: suspend () -> List<PostVersion>) : ViewModel() {
    private val _state = MutableStateFlow(EditHistoryState())
    val state: StateFlow<EditHistoryState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = EditHistoryState()
        viewModelScope.launch {
            _state.value = try {
                EditHistoryState(versions = read())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if ((e as? ApiException)?.status == 404) EditHistoryState(missing = true) else EditHistoryState(failed = true)
            }
        }
    }
}

/** What the version at [index] of [count] is called, newest first. */
internal fun versionName(index: Int, count: Int): String = when (index) {
    0 -> "Now"
    count - 1 -> "As first posted"
    else -> "Before"
}

@Composable
fun EditHistoryScreen(id: String) {
    val app = LocalApp.current
    val viewModel = viewModel(key = "edit-history-$id") { EditHistoryViewModel { app.api.postVersions(id) } }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopBar("Edit history", onBack = { app.navigator.pop() })
        val versions = state.versions
        when {
            state.missing -> Problem("This post is no longer available.", onRetry = null)
            state.failed -> Problem("This page could not be loaded. Check your connection and try again.", viewModel::load)
            versions == null -> Loading()
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = ListGutter, end = ListGutter, top = 12.dp, bottom = 12.dp + LocalTabBarClearance.current),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(versions) { i, version -> Version(id, version, versionName(i, versions.size)) }
            }
        }
    }
}

@Composable
private fun Version(id: String, version: PostVersion, name: String) {
    val colors = HeyNaija.colors
    Card {
        Column(Modifier.padding(16.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.ink, fontWeight = FontWeight.SemiBold)) { append(name) }
                    append(" · ${postedAt(Instant.parse(version.publishedAt))}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            if (version.text.isBlank()) {
                Text("No words, only what is attached.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = colors.muted)
            } else {
                PostText(
                    Post(id = id, text = version.text, links = version.links, hashtags = version.hashtags, createdAt = version.publishedAt),
                    Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

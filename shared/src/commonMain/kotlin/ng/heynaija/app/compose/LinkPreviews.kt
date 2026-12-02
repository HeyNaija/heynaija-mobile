package ng.heynaija.app.compose

import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.LinkPreview

/** A pause in typing before the card is asked for. */
const val LINK_PREVIEW_DEBOUNCE_MS = 600L

// While the server reads the page: ask again this often, this many times (about 15 seconds).
private const val POLL_MS = 1500L
private const val POLL_TRIES = 10
private val CACHE_FOR = 1.minutes
private const val CACHE_MAX = 50

/**
 * The card a post being written will show, as the web's composer finds it
 * (apps/web/app/ui/use-link-preview.ts): asked of the server for the address as
 * written, again every moment while the page is read. Cards already read are kept
 * for a minute, by the address as written, for every composer in the app.
 */
object LinkPreviews {
    private class Known(val preview: LinkPreview?, val at: kotlin.time.Instant)

    private val cache = LinkedHashMap<String, Known>()

    /** A fresh answer for [written]: true with the card (or null for none), false if it must be asked for. */
    fun known(written: String): Pair<Boolean, LinkPreview?> {
        val hit = cache[written] ?: return false to null
        return if (Clock.System.now() - hit.at <= CACHE_FOR) true to hit.preview else false to null
    }

    private fun remember(written: String, preview: LinkPreview?) {
        cache.remove(written)
        if (cache.size >= CACHE_MAX) cache.keys.firstOrNull()?.let { cache.remove(it) }
        cache[written] = Known(preview, Clock.System.now())
    }

    /**
     * The card for [written], or null for none. An error, the rate limit or the
     * switch being off means no card for now (the post still gets one if it can),
     * and nothing is kept, so the next pause in typing asks again.
     */
    suspend fun ask(api: HeyNaijaApi, written: String, wait: suspend (Long) -> Unit = { delay(it.milliseconds) }): LinkPreview? {
        known(written).let { (fresh, preview) -> if (fresh) return preview }
        repeat(POLL_TRIES) { tries ->
            val answer = try {
                api.linkPreview(written)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return null
            }
            if (!answer.pending) {
                remember(written, answer.preview)
                return answer.preview
            }
            if (tries < POLL_TRIES - 1) wait(POLL_MS)
        }
        return null
    }

    /** Forgets every card: for tests. */
    internal fun clear() = cache.clear()
}

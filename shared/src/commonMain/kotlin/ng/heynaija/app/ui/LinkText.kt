package ng.heynaija.app.ui

import ng.heynaija.app.api.PostHashtag
import ng.heynaija.app.api.PostLink
import ng.heynaija.app.api.PostMention
import ng.heynaija.app.api.TextLink

// How links are drawn in a post's text and in the post box, as on the web
// (apps/web/lib/mentions.ts and apps/web/lib/short-link.ts in HeyNaija/heynaija).
// Offsets are UTF-16 code units, which is how the API and Kotlin both count.

/**
 * A run of post text. [handle] marks an @mention, [tag] a #hashtag (as the API
 * names it), [href] a web address and where it leads. [label] is what to show for
 * an address written out: shorter, as people write it on a poster. [site] is set
 * for words with a link behind them: the site the link opens, shown after them.
 */
data class TextPart(
    val text: String,
    val handle: String? = null,
    val tag: String? = null,
    val href: String? = null,
    val label: String? = null,
    val site: String? = null,
)

private const val LABEL_MAX = 32

/** The whitespace JavaScript's `\s` and `trim()` know, which the API uses: Java's `\s` is ASCII only. */
private const val JS_SPACE = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

private fun Char.isJsSpace(): Boolean =
    this == '\t' || this == '\n' || this == '\u000B' || this == '\u000C' || this == '\r' || this == ' ' ||
        this == ' ' || this == ' ' || this in ' '..' ' || this == ' ' || this == ' ' ||
        this == ' ' || this == ' ' || this == '　' || this == '﻿'

/** [text] trimmed as the API trims it (JavaScript's `trim()`). */
fun jsTrim(text: String): String = text.trim { it.isJsSpace() }

/** The text split into code points, as JavaScript's `[...text]` splits it. */
private fun codePoints(text: String): List<String> {
    val points = ArrayList<String>(text.length)
    var i = 0
    while (i < text.length) {
        val pair = text[i].isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()
        points += text.substring(i, if (pair) i + 2 else i + 1)
        i += if (pair) 2 else 1
    }
    return points
}

private val SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)
private val WWW = Regex("^www\\.", RegexOption.IGNORE_CASE)

/** An address as people write it on a poster: "example.com/story", not "https://www.example.com/story/". */
fun linkLabel(written: String): String {
    val short = written.replace(SCHEME, "").replace(WWW, "").removeSuffix("/")
    val points = codePoints(short)
    return if (points.size > LABEL_MAX) points.take(LABEL_MAX - 1).joinToString("") + "…" else short
}

/** The site a link behind words opens, shown after the words: "medium.com". */
fun siteOf(url: String): String {
    val rest = url.substringAfter("://", "")
    if (rest.isEmpty()) return url
    val authority = rest.takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }.substringAfterLast('@')
    val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
    return host.lowercase().removePrefix("www.").ifEmpty { url }
}

// What an address in the text begins with, and what it leads to: only the web.
private val WEB_ADDRESS = Regex("^(?:https?://|www\\.)", RegexOption.IGNORE_CASE)

private sealed interface Span {
    val start: Int
    val length: Int

    data class Link(override val start: Int, override val length: Int, val href: String, val words: Boolean) : Span
    data class Mention(override val start: Int, override val length: Int, val handle: String) : Span
    data class Tag(override val start: Int, override val length: Int, val tag: String) : Span
}

/**
 * Splits post text around its mentions, hashtags and web addresses, in order. One
 * that does not fit the text (overlapping another, out of range, a mention not on
 * an @, a hashtag not on a #) is left as text. An address wins over an @handle or
 * a #hashtag inside it. An address written out must read as one; words with a link
 * behind them need only lead to the web.
 */
fun textParts(
    text: String,
    mentions: List<PostMention> = emptyList(),
    links: List<PostLink> = emptyList(),
    hashtags: List<PostHashtag> = emptyList(),
): List<TextPart> {
    val spans = (
        links.map { Span.Link(it.start, it.length, it.url, it.words) } +
            mentions.map { Span.Mention(it.start, it.length, it.handle) } +
            hashtags.map { Span.Tag(it.start, it.length, it.tag) }
        ).sortedWith(compareBy<Span> { it.start }.thenByDescending { it.length })
    val parts = mutableListOf<TextPart>()
    var at = 0
    for (span in spans) {
        val start = span.start
        val length = span.length
        if (start < at || length < 1 || start + length > text.length) continue
        val written = text.substring(start, start + length)
        val fits = when (span) {
            is Span.Link -> (span.words || WEB_ADDRESS.containsMatchIn(written)) && WEB_ADDRESS.containsMatchIn(span.href)
            is Span.Mention -> length >= 2 && text[start] == '@'
            is Span.Tag -> length >= 2 && text[start] == '#'
        }
        if (!fits) continue
        if (start > at) parts += TextPart(text.substring(at, start))
        parts += when (span) {
            is Span.Mention -> TextPart(written, handle = span.handle)
            is Span.Tag -> TextPart(written, tag = span.tag)
            is Span.Link -> if (span.words) TextPart(written, href = span.href, site = siteOf(span.href)) else TextPart(written, href = span.href, label = linkLabel(written))
        }
        at = start + length
    }
    if (at < text.length) parts += TextPart(text.substring(at))
    return parts
}

// The first web address written, as the API finds them (apps/api/src/links/link-text.ts);
// the API trims the punctuation after it and decides whether it is one at all.
private val CANDIDATE = Regex("(?<![\\p{L}\\p{M}\\p{N}_@/.:=-])(?:https?://|www\\.)[^$JS_SPACE<>\"]+", RegexOption.IGNORE_CASE)
private val SENTENCE_END = Regex("[.,;:!?'\"…]+$")

/** Where the first web address in [text] starts, or -1. */
fun addressAt(text: String): Int = CANDIDATE.find(text)?.range?.first ?: -1

/** The first web address in [text] as written, without the full stop or comma that ends a sentence after it. */
fun firstAddress(text: String): String? = CANDIDATE.find(text)?.value?.replace(SENTENCE_END, "")?.ifEmpty { null }

/**
 * A link in the post box drawn shorter than it is, once its card is showing:
 * [label] ("static.wikia.nocookie.net/marve…") stands in the text for [url], and
 * the full address is put back when the post is sent.
 */
data class ShortLink(val label: String, val url: String)

/**
 * [text] with the first [url] in it written as [label], and where a caret at
 * [caret] ends up. Null when [url] is not in the text.
 */
fun shorten(text: String, url: String, label: String, caret: Int): Pair<String, Int>? {
    val at = text.indexOf(url)
    if (at < 0) return null
    val next = text.substring(0, at) + label + text.substring(at + url.length)
    // After the address it moves back with the text; inside it, it goes to the label's end.
    val moved = when {
        caret >= at + url.length -> caret - url.length + label.length
        caret > at -> at + label.length
        else -> caret
    }
    return next to moved
}

/**
 * The text as it will be posted: the label put back as its address. A label that
 * has been edited is no longer the link, and the text goes as written.
 */
fun expand(text: String, short: ShortLink?): String {
    if (short == null) return text
    val at = text.indexOf(short.label)
    return if (at < 0) text else text.substring(0, at) + short.url + text.substring(at + short.label.length)
}

/** The short label's place in the text, and each link behind words, in order: what the highlight marks. */
fun linkRanges(text: String, short: ShortLink?, words: List<TextLink>): List<IntRange> {
    val at = if (short != null) text.indexOf(short.label) else -1
    val label = if (short != null && at >= 0) listOf(at until at + short.label.length) else emptyList()
    return (label + words.map { it.start until it.start + it.length }).sortedBy { it.first }
}

/**
 * Links behind words after [start] until [end] of the text was replaced by [inserted]
 * characters: those before the edit stay, those after it move with the text, and one
 * whose words were edited is dropped (the words stay, as plain text). Typing right
 * before or right after a link's words leaves it whole.
 */
fun moveLinksOver(links: List<TextLink>, start: Int, end: Int, inserted: Int): List<TextLink> {
    val shift = inserted - (end - start)
    return links.mapNotNull { link ->
        when {
            link.start + link.length <= start -> link
            link.start >= end -> link.copy(start = link.start + shift)
            else -> null
        }
    }
}

/**
 * Where [before] was edited to make [after], as the text field tells it: its selection
 * before the edit ([wasFrom]..[wasTo], either way round) and its caret after ([caret]).
 * The start and end of what was replaced in [before], and the end of what replaced it in
 * [after]; null when they do not account for the change (autocorrect rewriting a word
 * before the caret, a change made by the app).
 */
internal fun editAt(before: String, after: String, wasFrom: Int, wasTo: Int, caret: Int): Triple<Int, Int, Int>? {
    val start = minOf(wasFrom, wasTo, caret)
    val end = caret - (after.length - before.length)
    if (start < 0 || start > end || end > before.length || caret > after.length || start > caret) return null
    if (!before.regionMatches(0, after, 0, start)) return null
    if (!before.regionMatches(end, after, caret, before.length - end)) return null
    return Triple(start, end, caret)
}

/**
 * Links behind words after the box's text changed from [before] to [after], placed by
 * where the text field says the edit was ([editAt]): typing "at " just before "the
 * report" moves the link on "the report", where comparing the two texts alone would see
 * the "t" typed inside it. When the field's selection does not account for the change,
 * the texts are compared: what they share at the start and at the end was not edited.
 */
fun moveLinks(before: String, after: String, links: List<TextLink>, wasFrom: Int, wasTo: Int, caret: Int): List<TextLink> {
    if (before == after || links.isEmpty()) return links
    editAt(before, after, wasFrom, wasTo, caret)?.let { (start, end, to) -> return moveLinksOver(links, start, end, to - start) }
    val shortest = minOf(before.length, after.length)
    var head = 0
    while (head < shortest && before[head] == after[head]) head++
    var tail = 0
    while (tail < shortest - head && before[before.length - 1 - tail] == after[after.length - 1 - tail]) tail++
    return moveLinksOver(links, head, before.length - tail, after.length - tail - head)
}

/**
 * [text] with its line breaks as the API counts them, "\n" only ("\r\n" and a lone
 * "\r" pasted in become "\n"), and [links] moved to match.
 */
internal fun plainBreaks(text: String, links: List<TextLink>): Pair<String, List<TextLink>> {
    if ('\r' !in text) return text to links
    val plain = StringBuilder(text.length)
    val dropped = mutableListOf<Int>()
    for (i in text.indices) {
        val c = text[i]
        when {
            c != '\r' -> plain.append(c)
            i + 1 < text.length && text[i + 1] == '\n' -> dropped += i
            else -> plain.append('\n')
        }
    }
    fun moved(at: Int) = at - dropped.count { it < at }
    return plain.toString() to links.map { link ->
        val start = moved(link.start)
        link.copy(start = start, length = moved(link.start + link.length) - start)
    }
}

/**
 * What the post is sent as: the box's text with the short label put back as its
 * address, "\n" line breaks only, the ends trimmed (as the API trims them), and the
 * links behind words moved to match.
 */
fun toPost(text: String, short: ShortLink?, words: List<TextLink>): Pair<String, List<TextLink>> {
    val full = expand(text, short)
    val at = if (short != null) text.indexOf(short.label) else -1
    val grown = if (short != null && at >= 0) short.url.length - short.label.length else 0
    val (plain, links) = plainBreaks(full, words.map { it.copy(start = it.start + if (at >= 0 && it.start > at) grown else 0) })
    val lead = plain.length - plain.trimStart { it.isJsSpace() }.length
    return jsTrim(plain) to links.map { it.copy(start = it.start - lead) }
}

// The web's patterns below start "(?:^|[^\p{L}…_@-])": not after a letter, digit or one of those
// marks. Here that is a lookbehind, which means the same: Kotlin/Native's regex ignores the plain
// characters in a negated class that also holds a \p{…} category ([^\p{L}&] matches "&"), so on
// iOS "ada@gmail.com" read as a site and "a&#x26;b" as a hashtag.

// Words that read as a site, which the API refuses as a link's words (apps/api/src/links/link-text.ts).
private val LOOKS_LIKE_A_SITE = Regex(
    "(?<![\\p{L}\\p{N}_@-])(?:[\\p{L}\\p{N}-]+\\.)+(?:[a-z]{2,63}|xn--[a-z0-9-]{1,59})(?![\\p{L}\\p{N}_-])",
    RegexOption.IGNORE_CASE,
)
private val ADDRESS_START = Regex("(?:https?://|www\\.)", RegexOption.IGNORE_CASE)

// A mention or a hashtag in the words, which the API refuses there (apps/api/src/posts/posts.service.ts):
// each is a link of its own. The web's MENTION_OR_HASHTAG (apps/web/lib/short-link.ts).
private val MENTION_OR_HASHTAG = Regex(
    "(?<![\\p{L}\\p{M}\\p{N}_@/&#])(?:@[A-Za-z0-9_]{3,20}(?![\\p{L}\\p{M}\\p{N}_@])|#[\\p{M}\\p{N}_]*\\p{L})",
)

/** The most a link's words may be, in UTF-16 code units, as the API counts. */
const val LINK_WORDS_MAX = 200

/** Why [words] cannot carry a link, or null if they can. */
fun wordsRefusal(words: String): String? = when {
    words.contains('\r') || words.contains('\n') -> "Keep the words of a link on one line."
    ADDRESS_START.containsMatchIn(words) || LOOKS_LIKE_A_SITE.containsMatchIn(words) ->
        "The words of a link cannot be a web address. Write what it is, like “this article”."
    MENTION_OR_HASHTAG.containsMatchIn(words) -> "The words of a link cannot include a mention or a hashtag. They are links of their own."
    words.length > LINK_WORDS_MAX -> "Use fewer words for the link."
    else -> null
}

// The last part of a real host name, as the API wants it (apps/api/src/links/link-text.ts).
// The web's URL parser turns a name in another script into its xn-- form first; here
// such a name is taken as it is.
private val TOP_LEVEL = Regex("^(?:[a-z]{2,63}|xn--[a-z0-9-]{1,59}|\\p{L}{2,63})$", RegexOption.IGNORE_CASE)
private val HOST = Regex("^[\\p{L}\\p{M}\\p{N}._-]+$")
private val PORT = Regex("^[0-9]{0,5}$")

/**
 * What the Link button puts in the post for [typed]: a full web address the post will
 * link ("example.com/x" becomes "https://example.com/x"), or null for one it would not.
 */
fun linkToAdd(typed: String): String? {
    val value = jsTrim(typed)
    if (value.isEmpty() || value.any { it.isJsSpace() }) return null
    val written = if (SCHEME.containsMatchIn(value)) value else "https://$value"
    val authority = written.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }
    // A name and password before the site ("bank.com@evil.example") hide where it goes.
    if ('@' in authority) return null
    val host = authority.substringBefore(':')
    val port = authority.substringAfter(':', "")
    if (!PORT.matches(port) || (port.isNotEmpty() && port.toInt() > 65535)) return null
    if (!HOST.matches(host)) return null
    val labels = host.split('.')
    if (labels.size < 2 || !TOP_LEVEL.matches(labels.last())) return null
    return written
}

/** [link] for putting into [text] at [at], with a space on each side where it would touch a word. */
fun spaced(text: String, at: Int, link: String): String {
    val before = if (at > 0 && !text[at - 1].isJsSpace()) " " else ""
    val after = if (at < text.length && !text[at].isJsSpace()) " " else ""
    return "$before$link$after"
}

/** The box after the Link button put a link in it: its text, where the caret goes, and the links behind words. */
data class AddedLink(val text: String, val caret: Int, val links: List<TextLink>)

/**
 * Puts [words] (or, with none, the address [link] itself) over the selection
 * [selectionStart]..[selectionEnd] of [text], spaced from the words around it, with the
 * caret after them. Words carry the link behind them, replacing any link behind words
 * they now cover; the other links behind words move with the text.
 */
fun addLink(text: String, selectionStart: Int, selectionEnd: Int, words: String, link: String, links: List<TextLink>): AddedLink {
    val from = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    val to = maxOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    // Spaced against what is left once the selection is replaced.
    val padded = spaced(text.substring(0, from) + text.substring(to), from, words.ifEmpty { link })
    val next = text.substring(0, from) + padded + text.substring(to)
    val caret = from + padded.length
    val moved = moveLinksOver(links, from, to, padded.length)
    if (words.isEmpty()) return AddedLink(next, caret, moved)
    val added = TextLink(from + if (padded.startsWith(" ")) 1 else 0, words.length, link)
    val kept = moved.filter { it.start + it.length <= added.start || it.start >= added.start + added.length }
    return AddedLink(next, caret, (kept + added).sortedBy { it.start })
}

package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import ng.heynaija.app.api.PostHashtag
import ng.heynaija.app.api.PostLink
import ng.heynaija.app.api.PostMention
import ng.heynaija.app.api.TextLink

/** The web's tests for the same functions (apps/web/tests/short-link.test.mjs and text-links.test.mjs), and UTF-16 offsets. */
class LinkTextTest {
    private val url = "https://static.wikia.nocookie.net/marvelcinematicuniverse/images/2/27/Thanos_Infobox.png"
    private val label = "static.wikia.nocookie.net/marve…"
    private val short = ShortLink(label, url)

    @Test
    fun anAddressIsShownAsPeopleWriteIt() {
        assertEquals(label, linkLabel(url))
        assertEquals("example.com/story", linkLabel("https://www.example.com/story/"))
        assertEquals("bbc.com/news/world-africa-12345…", linkLabel("https://bbc.com/news/world-africa-1234567890"))
        // Cut by characters, never in the middle of one.
        assertEquals("x.ng/" + "😀".repeat(26) + "…", linkLabel("https://x.ng/" + "😀".repeat(40)))
    }

    @Test
    fun theSiteALinkOpens() {
        assertEquals("medium.com", siteOf("https://www.medium.com/swlh/story"))
        assertEquals("bbc.co.uk", siteOf("http://BBC.co.uk:8080/news?x=1"))
        assertEquals("example.com", siteOf("https://user@example.com/"))
    }

    @Test
    fun aLinkInTheBoxIsDrawnShortAndPostedInFull() {
        val text = "look $url wow"
        val done = shorten(text, url, label, text.length)
        assertEquals("look $label wow" to "look $label wow".length, done)
        assertEquals(text, expand(done!!.first, short))
        assertNull(shorten("no link here", url, label, 0))
    }

    @Test
    fun theCaretKeepsItsPlaceInTheWordsAroundTheLink() {
        val text = "look $url wow"
        assertEquals(2, shorten(text, url, label, 2)?.second, "before it")
        assertEquals(5 + label.length, shorten(text, url, label, 10)?.second, "inside it: to its end")
        assertEquals("look $label wo".length, shorten(text, url, label, text.length - 1)?.second, "after it")
    }

    @Test
    fun wordsWrittenAroundTheLabelAreKeptAndAnEditedLabelIsPostedAsWritten() {
        assertEquals("before $url after, more", expand("before $label after, more", short))
        val edited = label.dropLast(2)
        assertEquals("see $edited", expand("see $edited", short))
        assertEquals("see $url", expand("see $url", null))
    }

    @Test
    fun theLabelAndLinksBehindWordsAreMarked() {
        val text = "a $label b read this c"
        val words = listOf(TextLink(text.indexOf("read this"), 9, "https://medium.com/x"))
        val ranges = linkRanges(text, short, words)
        assertEquals(listOf(label, "read this"), ranges.map { text.substring(it.first, it.last + 1) })
        assertEquals(emptyList(), linkRanges("plain", short, emptyList()))
        assertEquals(emptyList(), linkRanges("plain", null, emptyList()))
    }

    /** [before] after the field's edit: its selection was [from]..[to] and its caret is now [caret]. */
    private fun typed(before: String, after: String, from: Int, to: Int, caret: Int, links: List<TextLink>) =
        moveLinks(before, after, links, from, to, caret)

    @Test
    fun linksBehindWordsMoveWithTheTextAndGoWhenTheirWordsAreEdited() {
        val link = TextLink(5, 12, "https://medium.com/x") // "this article"
        val before = "Read this article now"
        assertEquals(listOf(link.copy(start = 9)), typed(before, "Oh. $before", 0, 0, 4, listOf(link)), "typed before")
        assertEquals(listOf(link), typed(before, "$before, really", 21, 21, 29, listOf(link)), "typed after")
        assertEquals(listOf(link), typed(before, "Read this article!", 17, 21, 18, listOf(link)), "end changed")
        assertEquals(listOf(link), typed(before, "Read this articles now", 17, 17, 18, listOf(link)), "typed right after the words")
        assertEquals(listOf(link.copy(start = 6)), typed(before, "Read  this article now", 5, 5, 6, listOf(link)), "typed right before the words")
        assertEquals(emptyList(), typed(before, "Read that article now", 7, 9, 9, listOf(link)), "words edited")
        assertEquals(emptyList(), typed(before, "Read this artcle now", 14, 14, 13, listOf(link)), "a letter deleted inside them")
        assertEquals(emptyList(), typed(before, "", 0, 21, 0, listOf(link)), "cleared")
    }

    @Test
    fun typingJustBeforeTheWordsKeepsTheLinkEvenWhenTheLettersMatchThem() {
        // Typing "at " before "the report" one letter at a time. The "t" could have been
        // typed before or after the words' own "t"; the caret says before.
        val link = TextLink(5, 10, "https://example.com/report") // "the report"
        var text = "Read the report"
        var links = listOf(link)
        var caret = 5
        for (letter in "at ") {
            val next = text.substring(0, caret) + letter + text.substring(caret)
            links = typed(text, next, caret, caret, caret + 1, links)
            text = next
            caret++
        }
        assertEquals("Read at the report", text)
        assertEquals(listOf(link.copy(start = 8)), links)
        assertEquals("the report", text.substring(8, 18))
        // Comparing the texts alone would drop it.
        // Comparing the texts alone (no caret to go by) would have dropped it at the "t".
        assertEquals(emptyList(), moveLinks("Read athe report", "Read atthe report", listOf(link.copy(start = 6)), -1, -1, -1))
    }

    @Test
    fun aChangeTheCaretDoesNotExplainIsFoundByComparingTheTexts() {
        // Autocorrect rewrites "teh" before the caret into "the ": the field's caret was after "teh".
        val link = TextLink(9, 7, "https://example.com/") // "the end"
        val before = "Read teh the end"
        val after = "Read the  the end"
        assertEquals(listOf(link.copy(start = 10)), moveLinks(before, after, listOf(link), 8, 8, 9))
        // A deletion with the caret after it, and a paste over a selection.
        assertEquals(listOf(link.copy(start = 8)), moveLinks(before, "Read te the end", listOf(link), 8, 8, 7))
        assertEquals(listOf(link.copy(start = 12)), moveLinks(before, "Read pasted the end", listOf(link), 5, 8, 11))
    }

    @Test
    fun lineBreaksAreSentAsTheApiCountsThem() {
        val text = "One\r\ntwo\rthree read this"
        val (sent, links) = toPost(text, null, listOf(TextLink(text.indexOf("read"), 9, "https://a.com")))
        assertEquals("One\ntwo\nthree read this", sent)
        assertEquals(listOf(TextLink(sent.indexOf("read"), 9, "https://a.com")), links)
    }

    @Test
    fun aPostIsSentTrimmedWithTheLabelInFullAndTheLinksMovedToMatch() {
        val text = "  look $label then read this"
        val words = listOf(TextLink(text.indexOf("read this"), 9, "https://medium.com/x"))
        val (sent, links) = toPost(text, short, words)
        assertEquals("look $url then read this", sent)
        assertEquals(listOf(TextLink(sent.indexOf("read this"), 9, "https://medium.com/x")), links)
        assertEquals("hi there" to listOf(TextLink(3, 5, "https://a.com")), toPost(" hi there ", null, listOf(TextLink(4, 5, "https://a.com"))))
    }

    @Test
    fun offsetsAreUtf16CodeUnitsAsTheApiCountsThem() {
        // An emoji is two code units, and a no-break space is trimmed as the API trims it.
        val text = " 😀🇳🇬 read this"
        val (sent, links) = toPost(text, null, listOf(TextLink(text.indexOf("read"), 9, "https://a.com")))
        assertEquals("😀🇳🇬 read this", sent)
        assertEquals(listOf(TextLink(7, 9, "https://a.com")), links)
        assertEquals("read this", sent.substring(7, 16))
    }

    @Test
    fun theWordsOfALinkCannotPassForAnAddress() {
        assertNull(wordsRefusal("this article"))
        assertNull(wordsRefusal("e.g. this one"))
        // Not a site where the web's pattern says so: after an @ or an _ (Kotlin/Native once read these as sites).
        assertNull(wordsRefusal("write to ada@gmail.com"))
        assertNull(wordsRefusal("my_notes.txt"))
        for (bad in listOf("paypal.com", "go to www.gtbank.ng", "https://x.com", "two\nlines", "GTBank.NG login", "a".repeat(201))) {
            assertNotNull(wordsRefusal(bad), bad)
        }
    }

    @Test
    fun theWordsOfALinkCannotIncludeAMentionOrAHashtag() {
        val refused = "The words of a link cannot include a mention or a hashtag. They are links of their own."
        for (bad in listOf("thanks @bayo", "#EndSARS news", "@amaka_writes", "read (#Naija)", "about #Lagos2027", "news #ẹ̀kọ́")) {
            assertEquals(refused, wordsRefusal(bad), bad)
        }
        // An @ or # that is not a mention or a hashtag is fine, as the API finds them.
        for (fine in listOf("email me at ada@example", "number #1", "C# notes", "@ab is too short", "a&#x26;b", "this article")) {
            assertNull(wordsRefusal(fine), fine)
        }
        // A web address is refused for being one, first.
        assertEquals("The words of a link cannot be a web address. Write what it is, like “this article”.", wordsRefusal("@bayo at x.com"))
    }

    @Test
    fun theLinkButtonTakesAnAddressAsPeopleTypeIt() {
        assertEquals("https://example.com/story", linkToAdd(" example.com/story "))
        assertEquals("https://www.bbc.com/news", linkToAdd("www.bbc.com/news"))
        assertEquals("http://example.com", linkToAdd("http://example.com"))
        assertEquals("https://www.youtube.com/watch?v=bpD-JVy2zV4", linkToAdd("https://www.youtube.com/watch?v=bpD-JVy2zV4"))
        assertEquals("https://example.com:8080/x", linkToAdd("example.com:8080/x"))
        for (bad in listOf("", "hello", "not a link.com", "ftp://example.com", "javascript:alert(1)", "https://bank.com@evil.example", "192.168.0.1", "file.1", "example.com.")) {
            assertNull(linkToAdd(bad), bad)
        }
    }

    @Test
    fun anAddedLinkIsKeptApartFromTheWordsAroundIt() {
        assertEquals("https://a.com", spaced("", 0, "https://a.com"))
        assertEquals(" https://a.com", spaced("look", 4, "https://a.com"))
        assertEquals("https://a.com", spaced("look ", 5, "https://a.com"))
        assertEquals(" https://a.com ", spaced("lookhere", 4, "https://a.com"))
    }

    @Test
    fun theLinkButtonPutsWordsOverTheSelectionWithTheLinkBehindThem() {
        // "this article" selected: the same words now carry the link.
        val text = "Read this article now"
        val over = addLink(text, 5, 17, "this article", "https://medium.com/x", emptyList())
        assertEquals(AddedLink(text, 17, listOf(TextLink(5, 12, "https://medium.com/x"))), over)

        // At the end of a word: spaced from it, with the caret after the words.
        val after = addLink("Look", 4, 4, "here", "https://a.com", emptyList())
        assertEquals(AddedLink("Look here", 9, listOf(TextLink(5, 4, "https://a.com"))), after)

        // No words: the address goes in as written, and a link behind words after it moves.
        val earlier = TextLink(6, 4, "https://b.com")
        val address = addLink("Look: here", 0, 0, "", "https://a.com", listOf(earlier))
        assertEquals("https://a.com Look: here", address.text)
        assertEquals(listOf(earlier.copy(start = 20)), address.links)
        assertEquals("here", address.text.substring(20, 24))
    }

    @Test
    fun theFirstAddressIsFoundAsTheApiFindsIt() {
        assertEquals("https://example.com/a", firstAddress("See https://example.com/a. Then www.b.com"))
        assertEquals(4, addressAt("See https://example.com/a"))
        assertEquals("www.bbc.com/news", firstAddress("(www.bbc.com/news!)".drop(1).dropLast(1)))
        assertNull(firstAddress("no address, just a.com"))
        assertNull(firstAddress("mail@https://example.com"))
        // An address ends at a space, even one JavaScript knows and Java does not.
        assertEquals("https://example.com/x", firstAddress("https://example.com/x more"))
        assertEquals(-1, addressAt("plain"))
    }

    @Test
    fun wordsWithALinkBehindThemLinkToItAndNameTheSiteItOpens() {
        val text = "Read this article, or https://bbc.com/news/world-africa-1234567890"
        val parts = textParts(
            text,
            links = listOf(
                PostLink(5, 12, "https://www.medium.com/swlh/story", words = true),
                PostLink(22, 44, "https://bbc.com/news/world-africa-1234567890"),
            ),
        )
        assertEquals(
            listOf(
                TextPart("Read "),
                TextPart("this article", href = "https://www.medium.com/swlh/story", site = "medium.com"),
                TextPart(", or "),
                TextPart("https://bbc.com/news/world-africa-1234567890", href = "https://bbc.com/news/world-africa-1234567890", label = "bbc.com/news/world-africa-12345…"),
            ),
            parts,
        )
    }

    @Test
    fun aLinkBehindWordsThatDoesNotLeadToTheWebIsLeftAsWords() {
        assertEquals(listOf(TextPart("click me")), textParts("click me", links = listOf(PostLink(0, 8, "javascript:alert(1)", words = true))))
        // Without the mark, words are not an address and are not linked.
        assertEquals(listOf(TextPart("click me")), textParts("click me", links = listOf(PostLink(0, 8, "https://a.com"))))
    }

    @Test
    fun mentionsAndHashtagsMustStartWhereTheySay() {
        val text = "Hi @ada see #lagos at https://x.ng/@ada"
        val parts = textParts(
            text,
            mentions = listOf(PostMention(3, 4, "ada"), PostMention(35, 4, "ada")),
            links = listOf(PostLink(22, 17, "https://x.ng/@ada")),
            hashtags = listOf(PostHashtag(12, 6, "lagos"), PostHashtag(0, 2, "hi")),
        )
        assertEquals(
            listOf(
                TextPart("Hi "),
                TextPart("@ada", handle = "ada"),
                TextPart(" see "),
                TextPart("#lagos", tag = "lagos"),
                TextPart(" at "),
                TextPart("https://x.ng/@ada", href = "https://x.ng/@ada", label = "x.ng/@ada"),
            ),
            parts,
        )
    }

    @Test
    fun aFileShowsItsKindOnItsTile() {
        assertEquals("PDF", fileBadge("PDF · 1.9 MB"))
        assertEquals("DOC", fileBadge("Word document"))
        assertEquals("XLS", fileBadge("Spreadsheet · 20 KB"))
        assertEquals("FILE", fileBadge("Something new"))
        assertEquals("", fileBadge(null))
    }
}

package ng.heynaija.app.api

import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import ng.heynaija.app.PostChange
import ng.heynaija.app.editableAt
import ng.heynaija.app.withEdit

/** Editing a post (web ADR 0059): what the API sends and is sent, and what an edit does to the posts on screen. */
class PostEditsApiTest {
    private fun edited(id: String, text: String) = postJson(id, text = text).replace(
        "\"poll\": null,",
        "\"poll\": null, \"editedAt\": \"2026-11-06T11:20:00.000Z\", \"viewerEdit\": { \"until\": \"2026-11-06T12:00:00.000Z\", \"left\": 4 },",
    )

    @Test
    fun savesTheWordsAndTheLinksBehindThem() = runTest {
        val server = FakeServer(token = "t") { HttpStatusCode.OK to edited("p1", "Read this") }

        val post = server.api.editPost("p1", "Read this", listOf(TextLink(5, 4, "https://punchng.com/")))

        val request = server.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertTrue(request.url.encodedPath.endsWith("/v1/posts/p1/text"), request.url.encodedPath)
        assertEquals("""{"text":"Read this","textLinks":[{"start":5,"length":4,"url":"https://punchng.com/"}]}""", (request.body as TextContent).text)
        assertEquals("2026-11-06T11:20:00.000Z", post.editedAt)
        assertEquals(ViewerEdit("2026-11-06T12:00:00.000Z", 4), post.viewerEdit)
    }

    @Test
    fun aRefusalCarriesItsCode() = runTest {
        val server = FakeServer(token = "t") { HttpStatusCode.Conflict to """{ "statusCode": 409, "code": "edit_time_over", "message": "That time is over." }""" }
        assertEquals("edit_time_over", assertFailsWith<ApiException> { server.api.editPost("p1", "Late", emptyList()) }.code)
    }

    @Test
    fun readsWhatItSaidBefore() = runTest {
        val server = FakeServer {
            HttpStatusCode.OK to """{ "versions": [
                { "text": "Good morning", "links": [], "hashtags": [], "publishedAt": "2026-11-06T11:20:00.000Z" },
                { "text": "Good mornin", "links": [], "hashtags": [], "publishedAt": "2026-11-06T11:00:00.000Z" } ] }"""
        }
        assertEquals(listOf("Good morning", "Good mornin"), server.api.postVersions("p1").map { it.text })
        assertTrue(server.requests.single().url.encodedPath.endsWith("/v1/posts/p1/versions"))
    }

    @Test
    fun anOlderServerSendsNeither() = runTest {
        val server = FakeServer { HttpStatusCode.OK to pageJson(postJson("p1")) }
        val post = server.api.latest().posts.single()
        assertNull(post.editedAt)
        assertNull(post.viewerEdit)
        assertFalse(post.editableAt(Instant.parse(post.createdAt)))
    }

    @Test
    fun aPostCanBeEditedUntilItsTimeIsUpOrItsEditsAreUsed() {
        val post = Post(id = "p1", createdAt = "2026-11-06T11:00:00.000Z", viewerEdit = ViewerEdit("2026-11-06T12:00:00.000Z", 1))
        assertTrue(post.editableAt(Instant.parse("2026-11-06T11:59:59.000Z")))
        // A list left open for an hour stops offering it.
        assertFalse(post.editableAt(Instant.parse("2026-11-06T12:00:00.000Z")))
        assertFalse(post.copy(viewerEdit = ViewerEdit("2026-11-06T12:00:00.000Z", 0)).editableAt(Instant.parse("2026-11-06T11:30:00.000Z")))
    }

    @Test
    fun anEditKeepsThePostsPlaceInAListAndReachesItsQuotes() {
        val inList = Post(id = "p1", text = "Good mornin", createdAt = "2026-11-06T11:00:00.000Z", reason = "own", likeCount = 3, viewerLiked = true)
        val now = PostChange.Edited(Post(id = "p1", text = "Good morning", createdAt = inList.createdAt, editedAt = "2026-11-06T11:20:00.000Z"))

        val after = inList.withEdit(now)
        assertEquals("Good morning", after.text)
        assertEquals("2026-11-06T11:20:00.000Z", after.editedAt)
        assertEquals("own", after.reason)
        assertTrue(after.viewerLiked)

        val quoting = Post(id = "p2", text = "So true", createdAt = inList.createdAt, quote = QuotedPost(id = "p1", authorHandle = "ada", text = "Good mornin"))
        assertEquals("Good morning", quoting.withEdit(now).quote?.text)
        assertEquals("2026-11-06T11:20:00.000Z", quoting.withEdit(now).quote?.editedAt)
        assertEquals("So true", quoting.withEdit(now).text)

        val other = Post(id = "p3", text = "Unrelated", createdAt = inList.createdAt)
        assertEquals(other, other.withEdit(now))
    }
}

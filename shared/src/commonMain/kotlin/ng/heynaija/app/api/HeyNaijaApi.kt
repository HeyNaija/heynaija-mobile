package ng.heynaija.app.api

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Posts per page; the API allows 1 to 100 and defaults to 30. */
const val PAGE_SIZE = 20

/** People per page in a profile's lists, as on the web (ADR 0046 in the web repository). */
const val PEOPLE_PAGE_SIZE = 30

/**
 * The API said no. [status] is the HTTP status, [code] the API's own name for
 * the refusal where it gives one (`reply_not_allowed`, `reauth_required`, ...),
 * and [message] its words, fit to show. [details] is the whole answer, for the
 * fields some refusals add beside them (a Gist's `startsAt`, say).
 */
class ApiException(val status: Int, val code: String?, message: String?, val details: JsonObject? = null) : Exception(message ?: "HTTP $status") {
    /** A field the refusal carries at its top level, as text: `startsAt`, `gistId`. */
    fun detail(name: String): String? = (details?.get(name) as? JsonPrimitive)?.contentOrNull
}

/** The parts of a new post; see `newPost` in apps/api/src/posts/posts.service.ts. */
data class NewPost(
    val text: String,
    val replyTo: String? = null,
    val quote: String? = null,
    val community: String? = null,
    /** A new post in this circle (ADR 0053): its ID. Replies and updates stay where their conversation is, and send none. */
    val circle: String? = null,
    val images: List<Pair<String, String>> = emptyList(),
    val poll: NewPoll? = null,
    /** Null: everyone's, or for an update its story's first post's setting. */
    val replyAudience: String? = "everyone",
    /** An update to this story: its first post. */
    val storyOf: String? = null,
    /** A ready video's upload ID and its description. */
    val video: Pair<String, String>? = null,
    /** A GIF from GIPHY or KLIPY (`{ provider, id, description }`). Not sent with pictures, video or a poll. */
    val gif: NewGif? = null,
    /** Marked sensitive by its author (ADR 0020). */
    val sensitive: Boolean = false,
    /** Notify every member of [community] (ADR 0029): its moderators only, once a day. */
    val announce: Boolean = false,
    /** Links behind words (the Link button): UTF-16 offsets into [text], which must already be trimmed. */
    val textLinks: List<TextLink> = emptyList(),
)

/** A link behind words: where the words are in the post's text (UTF-16 code units), and the address. */
data class TextLink(val start: Int, val length: Int, val url: String)

/** Links behind words as a post or a Gist reply sends them. */
private fun kotlinx.serialization.json.JsonObjectBuilder.putTextLinks(links: List<TextLink>) {
    put("textLinks", buildJsonArray {
        for (link in links) add(buildJsonObject { put("start", link.start); put("length", link.length); put("url", link.url) })
    })
}

data class NewPoll(val options: List<String>, val multiple: Boolean, val expiresIn: String)

data class NewGif(val provider: String, val id: String, val description: String = "")

/**
 * The HeyNaija API. Every call carries the session token, when there is one, as
 * `Authorization: Bearer` (ADR 0022 in the web repository); public reads work
 * without. `engine` is for tests; the app uses OkHttp on Android and URLSession on
 * iOS. [onSignedOut] hears of a 401 on a call that sent a token: the session has
 * ended elsewhere.
 */
class HeyNaijaApi(
    private val server: () -> Server = { Servers.current },
    private val token: () -> String? = { null },
    engine: HttpClientEngine? = null,
    private val onSignedOut: () -> Unit = {},
) {
    private val client = engine?.let { HttpClient(it) { setUp() } } ?: HttpClient { setUp() }

    private fun HttpClientConfig<*>.setUp() {
        install(ContentNegotiation) { json(json) }
        // Patchy mobile data: give up on a stalled request rather than spin forever.
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 30_000
        }
        // Only the API gets the token: never an upload URL, which has its own signature.
        install(createClientPlugin("Session") {
            onRequest { request, _ ->
                val token = token()
                if (token != null && request.url.buildString().startsWith(server().api)) {
                    request.headers[HttpHeaders.Authorization] = "Bearer $token"
                }
            }
        })
    }

    private fun url(path: String) = "${server().api}/v1$path"

    private suspend fun check(response: HttpResponse): HttpResponse {
        if (response.status.isSuccess()) return response
        val status = response.status.value
        if (status == 401 && response.call.request.headers[HttpHeaders.Authorization] != null) onSignedOut()
        val body = runCatching { json.parseToJsonElement(response.bodyAsText()).jsonObject }.getOrNull()
        val code = (body?.get("code") as? JsonPrimitive)?.contentOrNull
            ?: ((body?.get("message") as? JsonObject)?.get("code") as? JsonPrimitive)?.contentOrNull
        val message = when (val m = body?.get("message")) {
            is JsonPrimitive -> m.contentOrNull
            is JsonArray -> (m.firstOrNull() as? JsonPrimitive)?.contentOrNull
            is JsonObject -> (m["message"] as? JsonPrimitive)?.contentOrNull
            else -> null
        }
        throw ApiException(status, code, message, body)
    }

    private suspend inline fun <reified T> get(path: String, crossinline block: HttpRequestBuilder.() -> Unit = {}): T =
        check(client.get(url(path)) { block() }).body()

    private suspend fun send(method: String, path: String, body: JsonObject? = null): HttpResponse {
        val build: HttpRequestBuilder.() -> Unit = {
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
        return check(
            when (method) {
                "POST" -> client.post(url(path), build)
                "PUT" -> client.put(url(path), build)
                "PATCH" -> client.patch(url(path), build)
                else -> client.delete(url(path), build)
            },
        )
    }

    private fun HttpRequestBuilder.page(cursor: String?, limit: Int = PAGE_SIZE) {
        parameter("limit", limit)
        if (cursor != null) parameter("cursor", cursor)
    }

    private fun seg(value: String) = value.encodeURLPathPart()

    // Who is signed in

    suspend fun me(): Me = get("/me")

    /** Drops the API's cached lookup of this session, before Kratos ends it. */
    suspend fun logout() {
        send("POST", "/logout")
    }

    // Feeds

    /** Latest: every post on HeyNaija, newest first, not ranked. Public. */
    suspend fun latest(cursor: String? = null, limit: Int = PAGE_SIZE): FeedPage = get("/feed") { page(cursor, limit) }

    /** Posts from people and communities the member follows. */
    suspend fun following(cursor: String? = null): FeedPage = get("/feed/following") { page(cursor) }

    /** Discover, ranked as of [at] (ISO 8601) on its first page so loading it again keeps the order. */
    suspend fun discover(cursor: String? = null, at: String? = null): FeedPage = get("/feed/discover") {
        page(cursor)
        if (cursor == null && at != null) parameter("at", at)
    }

    suspend fun bookmarks(cursor: String? = null): FeedPage = get("/bookmarks") { page(cursor) }

    suspend fun hashtag(tag: String, cursor: String? = null): FeedPage = get("/hashtags/${seg(tag)}/posts") { page(cursor) }

    /** [filter] is 'posts', 'replies' or 'media'. */
    suspend fun memberPosts(handle: String, filter: String, cursor: String? = null): FeedPage =
        get("/members/${seg(handle)}/posts") {
            parameter("filter", filter)
            page(cursor)
        }

    suspend fun communityPosts(slug: String, cursor: String? = null): FeedPage =
        get("/communities/${seg(slug)}/posts") { page(cursor) }

    // Posts and threads

    suspend fun thread(id: String, oldestFirst: Boolean = false): ThreadPage = get("/posts/${seg(id)}") {
        // On a story's first post: its first updates, the later ones folded after them (web ADR 0024).
        parameter("updates", "first")
        if (oldestFirst) parameter("order", "oldest")
    }

    suspend fun replies(id: String, cursor: String?, oldestFirst: Boolean = false): ReplyPage =
        get("/posts/${seg(id)}/replies") {
            parameter("order", if (oldestFirst) "oldest" else "newest")
            if (cursor != null) parameter("cursor", cursor)
        }

    suspend fun post(id: String): Post = get("/posts/${seg(id)}/post")

    suspend fun createPost(post: NewPost): Created {
        val body = buildJsonObject {
            put("text", post.text)
            post.replyTo?.let { put("replyTo", it) }
            post.quote?.let { put("quote", it) }
            post.community?.let { put("community", it) }
            post.circle?.let { put("circle", it) }
            if (post.images.isNotEmpty()) {
                put("images", buildJsonArray {
                    for ((id, alt) in post.images) add(buildJsonObject { put("id", id); put("alt", alt) })
                })
            }
            post.video?.let { (id, description) ->
                put("video", buildJsonObject { put("id", id); put("description", description) })
            }
            post.gif?.let { gif ->
                put("gif", buildJsonObject {
                    put("provider", gif.provider)
                    put("id", gif.id)
                    put("description", gif.description)
                })
            }
            post.poll?.let { poll ->
                put("poll", buildJsonObject {
                    put("multiple", poll.multiple)
                    put("expiresIn", poll.expiresIn)
                    put("options", buildJsonArray { for (option in poll.options) add(JsonPrimitive(option)) })
                })
            }
            post.replyAudience?.let { put("replyAudience", it) }
            post.storyOf?.let { put("storyOf", it) }
            if (post.sensitive) put("sensitive", true)
            if (post.announce) put("announce", true)
            if (post.textLinks.isNotEmpty()) putTextLinks(post.textLinks)
        }
        return send("POST", "/posts", body).body()
    }

    /**
     * The card a post being written will show for the address in [url], as the
     * composer found it. Needs a session and the `linkPreviews` flag (404 without);
     * 60 a minute. Ask again while [DraftLinkPreview.pending].
     */
    suspend fun linkPreview(url: String): DraftLinkPreview = get("/link-preview") { parameter("url", url) }

    /**
     * Changes the words of the member's own post (web ADR 0059), and answers with the
     * post as it now is. [text] must already be trimmed, as in [createPost]. Refused
     * with `edit_time_over`, `edits_used`, `not_editable`, `post_empty` or `not_in_circle`.
     */
    suspend fun editPost(id: String, text: String, textLinks: List<TextLink>): Post =
        send("PUT", "/posts/${seg(id)}/text", buildJsonObject {
            put("text", text)
            if (textLinks.isNotEmpty()) putTextLinks(textLinks)
        }).body()

    /** What a post says now and what it said before each edit, newest first. */
    suspend fun postVersions(id: String): List<PostVersion> = get<PostVersions>("/posts/${seg(id)}/versions").versions

    suspend fun deletePost(id: String) { send("DELETE", "/posts/${seg(id)}") }

    suspend fun setLike(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/posts/${seg(id)}/like") }

    suspend fun setRepost(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/posts/${seg(id)}/repost") }

    suspend fun setBookmark(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/posts/${seg(id)}/bookmark") }

    /** A page of a story's updates, oldest first. */
    suspend fun storyUpdates(id: String, cursor: String?): FeedPage = get("/posts/${seg(id)}/updates") {
        parameter("limit", 100)
        if (cursor != null) parameter("cursor", cursor)
    }

    /** Follow a story to be told about each new update, or stop. */
    suspend fun setStoryFollow(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/posts/${seg(id)}/story-follow") }

    suspend fun setProfilePin(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/posts/${seg(id)}/pin") }

    /** The author marks their own post sensitive, or takes their own mark off (ADR 0020). */
    suspend fun setSensitive(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/posts/${seg(id)}/sensitive") }

    /** [audience] is 'everyone', 'following' or 'mentioned'. */
    suspend fun setReplyAudience(id: String, audience: String) {
        send("PUT", "/posts/${seg(id)}/reply-audience", buildJsonObject { put("audience", audience) })
    }

    suspend fun vote(id: String, optionIds: List<String>) {
        send("PUT", "/posts/${seg(id)}/poll/vote", buildJsonObject {
            put("optionIds", buildJsonArray { for (option in optionIds) add(JsonPrimitive(option)) })
        })
    }

    // Members

    /** A profile, or [ApiException] 404; a handle given up recently answers 404 with `movedTo`. */
    suspend fun profile(handle: String): Profile = get("/members/${seg(handle)}")

    suspend fun setFollow(handle: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/members/${seg(handle)}/follow") }

    /**
     * The bell on a profile (ADR 0047 in the web repository): told about each new post
     * of someone the member follows. Refused with 403 `not_following`, or `unavailable`
     * (on a minor's profile, for someone the minor does not follow).
     */
    suspend fun setBell(handle: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/members/${seg(handle)}/bell") }

    /**
     * A page of one of the lists on a profile (ADR 0046 in the web repository), newest
     * follow first. Needs a session. [FollowListAnswer.Hidden] when the viewer blocked
     * the member, or the list is a minor's; [FollowListAnswer.Missing] when there is no
     * such member for the viewer. Anything else the API refuses is an [ApiException].
     */
    suspend fun followList(handle: String, list: FollowList, cursor: String? = null): FollowListAnswer =
        try {
            FollowListAnswer.Shown(get<FollowListPage>("/members/${seg(handle)}/${list.api}") { page(cursor, PEOPLE_PAGE_SIZE) })
        } catch (e: ApiException) {
            val hidden = ListHidden.entries.firstOrNull { it.code == e.code }
            when {
                e.status == 404 -> FollowListAnswer.Missing
                e.status == 403 && hidden != null -> FollowListAnswer.Hidden(hidden)
                else -> throw e
            }
        }

    suspend fun setBlock(handle: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/members/${seg(handle)}/block") }

    suspend fun setMute(handle: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/members/${seg(handle)}/mute") }

    suspend fun updateProfile(displayName: String, bio: String) {
        send("PUT", "/me/profile", buildJsonObject {
            put("displayName", displayName)
            put("bio", bio)
        })
    }

    /** The member's choices about posts marked sensitive (ADR 0020); a null one stays as it is. */
    suspend fun setSensitiveSettings(showMedia: Boolean? = null, markPosts: Boolean? = null) {
        send("PUT", "/me/sensitive", buildJsonObject {
            showMedia?.let { put("showMedia", it) }
            markPosts?.let { put("markPosts", it) }
        })
    }

    // Uploads: start, PUT the file to the URL given, then complete.

    /** [kind] is 'avatar' or 'images'. */
    suspend fun startUpload(kind: String, contentType: String, bytes: Int): Upload =
        send("POST", "/me/$kind/upload", buildJsonObject {
            put("contentType", contentType)
            put("bytes", bytes)
        }).body()

    suspend fun putFile(upload: Upload, contentType: String, data: ByteArray) {
        val response = client.put(upload.uploadUrl) {
            header(HttpHeaders.ContentType, contentType)
            setBody(data)
            // A photo on a slow connection takes longer than an API call.
            timeout { requestTimeoutMillis = 120_000 }
        }
        if (!response.status.isSuccess()) throw ApiException(response.status.value, "upload_failed", "The picture could not be sent.")
    }

    /** Finishes an avatar upload; answers with the new avatar's path. */
    suspend fun completeAvatar(mediaId: String): String? =
        send("POST", "/me/avatar/${seg(mediaId)}/complete").body<JsonObject>()["avatar"]?.jsonPrimitive?.contentOrNull

    suspend fun removeAvatar() { send("DELETE", "/me/avatar") }

    /** Finishes a post image's upload; it is processed in the background. */
    suspend fun completeImage(mediaId: String): UploadStatus = send("POST", "/me/images/${seg(mediaId)}/complete").body()

    /** 'processing', 'ready' or 'failed'. */
    suspend fun imageStatus(mediaId: String): UploadStatus = get("/me/images/${seg(mediaId)}")

    // A post's video (ADR 0019, 0021): parts go straight to storage, then the worker makes it ready.

    suspend fun startVideoUpload(contentType: String, bytes: Long, durationMs: Long?): VideoPlan =
        send("POST", "/me/videos/upload", buildJsonObject {
            put("contentType", contentType)
            put("bytes", bytes)
            if (durationMs != null) put("durationMs", durationMs)
        }).body()

    /** After a broken upload: the parts already stored, and fresh URLs for the rest. */
    suspend fun resumeVideoUpload(mediaId: String): VideoPlan = get("/me/videos/${seg(mediaId)}/upload")

    suspend fun putVideoPart(part: VideoPart, data: ByteArray) {
        val response = client.put(part.url) {
            setBody(data)
            timeout { requestTimeoutMillis = 300_000 }
        }
        if (!response.status.isSuccess()) throw ApiException(response.status.value, "upload_failed", "Part of the video could not be sent.")
    }

    suspend fun completeVideoUpload(mediaId: String): VideoStatus = send("POST", "/me/videos/${seg(mediaId)}/complete").body()

    suspend fun videoStatus(mediaId: String): VideoStatus = get("/me/videos/${seg(mediaId)}")

    suspend fun removeVideo(mediaId: String) { send("DELETE", "/me/videos/${seg(mediaId)}") }

    // Communities

    suspend fun communities(): List<Community> = get("/communities")

    suspend fun community(slug: String): Community = get("/communities/${seg(slug)}")

    suspend fun setMembership(slug: String, on: Boolean) {
        send(if (on) "PUT" else "DELETE", "/communities/${seg(slug)}/membership")
    }

    /** Whether the member is told when a moderator notifies the whole community (ADR 0029). */
    suspend fun setAnnouncements(slug: String, on: Boolean) {
        send(if (on) "PUT" else "DELETE", "/communities/${seg(slug)}/announcements")
    }

    // Search and topics

    /** [q] of 2 to 80 characters. */
    suspend fun search(q: String): SearchResults = get("/search") { parameter("q", q) }

    /** Members whose handle starts with [q] (1 to 20 letters, numbers or _), for an @mention. */
    suspend fun mentionSuggestions(q: String): MentionPage = get("/search/mentions") { parameter("q", q) }

    /** [ApiException] 404 when trending topics are switched off. */
    suspend fun trendingTopics(): TrendingTopics = get("/topics/trending")

    /** The GIF providers' keys this server has. A server from before it gave the apps any has none. */
    suspend fun gifSettings(): GifSettings =
        try {
            get("/gifs/settings")
        } catch (e: ApiException) {
            if (e.status == 404) GifSettings() else throw e
        }

    // Notifications

    suspend fun notifications(cursor: String? = null): NotificationPage = get("/notifications") { page(cursor) }

    /** Marks everything up to [upTo], the newest the member has seen, as read. */
    suspend fun markRead(upTo: String) { send("POST", "/notifications/read", buildJsonObject { put("upTo", upTo) }) }

    suspend fun notificationPreferences(): Map<String, Boolean> = get("/notifications/preferences")

    suspend fun setNotificationPreference(key: String, on: Boolean): Map<String, Boolean> =
        send("PUT", "/notifications/preferences", buildJsonObject { put(key, on) }).body()

    suspend fun setNotificationPreferences(changes: Map<String, Boolean>): Map<String, Boolean> =
        send("PUT", "/notifications/preferences", buildJsonObject { for ((key, on) in changes) put(key, on) }).body()

    /**
     * The push services this server pushes to the apps through (ADRs 0023 and 0026
     * in the web repository): "fcm", "apns", "apns_sandbox". A server from before
     * iOS had push says only whether it pushes to Android.
     */
    suspend fun pushServices(): List<String> = get<PushKey>("/push/key").let { it.appServices ?: if (it.app) listOf("fcm") else emptyList() }

    /**
     * Pushes the member's notifications to this installation from now on: its
     * [token] with the push service ([service], as [PushDevice.service] says), and
     * the [key] the server seals what it sends with. [ApiException] 404 when the
     * server does not push through that service.
     */
    suspend fun registerPushDevice(service: String, token: String, key: String) {
        send("POST", "/push/devices", buildJsonObject {
            put("service", service)
            put("token", token)
            put("key", key)
        })
    }

    /**
     * After signing in with Apple: the server trades Apple's one-time [code] for a
     * token it revokes when the account is erased, as Apple requires (ADR 0026 in
     * the web repository). [ApiException] 404 where the server has no Apple key,
     * 400 when Apple refuses the code.
     */
    suspend fun keepAppleToken(code: String) {
        send("POST", "/apple/token", buildJsonObject { put("code", code) })
    }

    /** Stops pushing to this installation: before signing out. */
    suspend fun removePushDevice(service: String, token: String) {
        send("POST", "/push/devices/remove", buildJsonObject {
            put("service", service)
            put("token", token)
        })
    }

    // Safety

    /** [target] is `"postId" to id` or `"handle" to handle`. */
    suspend fun report(target: Pair<String, String>, reason: String, details: String) {
        send("POST", "/reports", buildJsonObject {
            put(target.first, target.second)
            put("reason", reason)
            put("details", details)
        })
    }

    /** Report a safety concern (Settings): what a member saw or what happened to them, not tied to one post or account. */
    suspend fun reportConcern(reason: String, details: String) {
        send("POST", "/reports/concern", buildJsonObject {
            put("reason", reason)
            put("details", details)
        })
    }

    // The welcome steps and the date of birth

    suspend fun suggestions(communities: List<String>): List<Suggestion> =
        get("/me/onboarding/suggestions") { parameter("communities", communities.joinToString(",")) }

    suspend fun completeOnboarding(communities: List<String>, follow: List<String>) {
        send("POST", "/me/onboarding/complete", buildJsonObject {
            put("communities", buildJsonArray { for (c in communities) add(JsonPrimitive(c)) })
            put("follow", buildJsonArray { for (h in follow) add(JsonPrimitive(h)) })
        })
    }

    suspend fun skipOnboarding() { send("POST", "/me/onboarding/skip") }

    /**
     * YYYY-MM-DD, for members who joined before signup asked. Answers 'recorded',
     * 'suspended' (under the minimum age, until a moderator looks), 'already_given'
     * or 'not_a_date'.
     */
    suspend fun giveBirthDate(birthDate: String): String =
        send("POST", "/me/birth-date", buildJsonObject { put("birthDate", birthDate) }).body<JsonObject>()["outcome"]
            ?.jsonPrimitive?.contentOrNull ?: "not_a_date"

    // Signup's checks, before the Kratos flow

    suspend fun inviteUsable(code: String): Boolean =
        send("POST", "/invites/check", buildJsonObject { put("code", code) }).body<JsonObject>()["usable"]
            ?.jsonPrimitive?.contentOrNull == "true"

    /** 'allowed', 'too_young' or 'not_a_date', and the youngest age that may join. */
    /** Who may join now, and whether signup asks for a date of birth or the "I am 18 or older" box. */
    suspend fun signupAge(): SignupAge = get("/signup/age")

    suspend fun checkAge(birthDate: String): Pair<String, Int> {
        val answer = send("POST", "/signup/age", buildJsonObject { put("birthDate", birthDate) }).body<JsonObject>()
        return (answer["outcome"]?.jsonPrimitive?.contentOrNull ?: "not_a_date") to
            (answer["joinAge"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 18)
    }

    // Gists (ADR 0017): every route answers 404 to a member who may not see the Gist, or Gists at all.

    /** The live Gists the member may join, newest first. */
    suspend fun liveGists(): List<LiveGist> = get<LiveGists>("/gists/live").items

    /** Starts a Gist now, with the member as host; 409 `already_hosting` when one of theirs is live. */
    suspend fun startGist(title: String): GistView = send("POST", "/gists", buildJsonObject { put("title", title) }).body()

    suspend fun gist(id: String): GistView = get("/gists/${seg(id)}")

    /** A LiveKit token and the member's role. Also the call that reconnects. */
    suspend fun joinGist(id: String): GistJoin = send("POST", "/gists/${seg(id)}/join").body()

    suspend fun leaveGist(id: String) { send("POST", "/gists/${seg(id)}/leave") }

    /** Once connected: sets the member's LiveKit permissions to their role, so a speaker may publish. */
    suspend fun syncGist(id: String) { send("POST", "/gists/${seg(id)}/sync") }

    suspend fun setSpeakRequest(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/gists/${seg(id)}/speak-request") }

    /** Host and co-hosts: requests to speak, oldest first. */
    suspend fun speakRequests(id: String): List<SpeakRequest> = get<SpeakRequests>("/gists/${seg(id)}/requests").items

    /** Host and co-hosts: who is listening. */
    suspend fun gistListeners(id: String): List<Person> = get<GistPeople>("/gists/${seg(id)}/listeners").items

    /** Lets a listener speak (approving a request, or inviting them). */
    suspend fun addSpeaker(id: String, memberId: String) { send("PUT", "/gists/${seg(id)}/speakers/${seg(memberId)}") }

    /** Back to the listeners; a speaker can do this to themselves. */
    suspend fun demoteSpeaker(id: String, memberId: String) { send("DELETE", "/gists/${seg(id)}/speakers/${seg(memberId)}") }

    suspend fun addCohost(id: String, memberId: String) { send("PUT", "/gists/${seg(id)}/cohosts/${seg(memberId)}") }

    suspend fun muteInGist(id: String, memberId: String) { send("POST", "/gists/${seg(id)}/members/${seg(memberId)}/mute") }

    suspend fun removeFromGist(id: String, memberId: String) { send("DELETE", "/gists/${seg(id)}/members/${seg(memberId)}") }

    /** Host only: lock the room, or open and close requests to speak. */
    suspend fun gistSettings(id: String, locked: Boolean? = null, requestsOpen: Boolean? = null): GistView =
        send("PATCH", "/gists/${seg(id)}", buildJsonObject {
            locked?.let { put("locked", it) }
            requestsOpen?.let { put("requestsOpen", it) }
        }).body()

    /** Host only: ends it for everyone. */
    suspend fun endGist(id: String) { send("POST", "/gists/${seg(id)}/end") }

    // Scheduled Gists: scheduling and moving one are done on the website; the apps show them, remind, start and cancel.

    /** Scheduled Gists in the next 7 days that the member may open, soonest first, at most 5. */
    suspend fun upcomingGists(): List<UpcomingGist> = get<UpcomingGists>("/gists/upcoming").items

    /**
     * A notification when the host starts the Gist, or not. 409 `gist_ended`; 400
     * `invalid` with the reason in words ("You are hosting it.").
     */
    suspend fun setGistReminder(id: String, on: Boolean) { send(if (on) "PUT" else "DELETE", "/gists/${seg(id)}/reminder") }

    /**
     * Host only: starts a scheduled Gist, from 15 minutes before its time, and answers
     * with it live. 409 `too_early` (with `startsAt`), `already_hosting` (with `gistId`,
     * the host's live one) or `gist_ended`; 403 `listen_only`; 503 `livekit_unavailable`.
     */
    suspend fun startScheduledGist(id: String): GistView = send("POST", "/gists/${seg(id)}/start").body()

    /** Host only: a scheduled Gist ends before it starts, and those who asked for a reminder are told. */
    suspend fun cancelGist(id: String) { send("POST", "/gists/${seg(id)}/cancel") }

    // A Gist's replies: posts read and written only through the Gist.

    suspend fun gistReplies(id: String, cursor: String? = null): GistReplies = get("/gists/${seg(id)}/replies") {
        parameter("order", "newest")
        if (cursor != null) parameter("cursor", cursor)
    }

    suspend fun gistReply(id: String, postId: String): Post = get("/gists/${seg(id)}/replies/${seg(postId)}")

    /** The replies under one reply in a Gist. */
    suspend fun gistReplyBranch(id: String, postId: String, cursor: String? = null, oldestFirst: Boolean = false): ReplyPage =
        get("/gists/${seg(id)}/replies/${seg(postId)}/replies") {
            parameter("order", if (oldestFirst) "oldest" else "newest")
            if (cursor != null) parameter("cursor", cursor)
        }

    /**
     * At the top of the Gist's replies, or under [replyTo], a reply in the same Gist. Text
     * only, with links behind words ([textLinks], offsets into [text]); the API answers 400
     * `text_links_invalid` for one it refuses.
     */
    suspend fun createGistReply(id: String, text: String, replyTo: String? = null, textLinks: List<TextLink> = emptyList()): Created =
        send("POST", "/gists/${seg(id)}/replies", buildJsonObject {
            put("text", text)
            replyTo?.let { put("replyTo", it) }
            if (textLinks.isNotEmpty()) putTextLinks(textLinks)
        }).body()

    suspend fun setGistReplyLike(id: String, postId: String, on: Boolean) {
        send(if (on) "PUT" else "DELETE", "/gists/${seg(id)}/replies/${seg(postId)}/like")
    }

    /** Host only: hides a reply from everyone, or shows it again. */
    suspend fun hideGistReply(id: String, postId: String, hidden: Boolean) {
        send(if (hidden) "PUT" else "DELETE", "/gists/${seg(id)}/replies/${seg(postId)}/hide")
    }

    /** Host only: 'everyone', 'following', 'mentioned' or 'off'. */
    suspend fun setGistReplyAudience(id: String, audience: String) {
        send("PUT", "/gists/${seg(id)}/replies/audience", buildJsonObject { put("audience", audience) })
    }

    // Games (ADR 0028): every route answers 404 while the `games` flag is off for the member.

    /** The games in registry order. */
    suspend fun games(): List<GameManifest> = get<GameList>("/games").games

    /** [board] is 'score', 'chess' or 'keno'; [period] "2026-11" or "all" (the current season when null). */
    suspend fun gameBoard(board: String, period: String? = null, filter: String = "everyone", community: String? = null, limit: Int = 50): GameBoard =
        get("/games/leaderboard") {
            parameter("board", board)
            parameter("filter", filter)
            parameter("limit", limit)
            if (period != null) parameter("period", period)
            if (community != null) parameter("community", community)
        }

    /** The season now, and every season with scores, newest first. */
    suspend fun gameSeasons(): GameSeasons = get("/games/seasons")

    suspend fun gameScoring(): GameScoring = get("/games/scoring")

    // Chess, played on Lichess

    suspend fun chess(): ChessOverview = get("/games/chess")

    /**
     * Where to send the member to connect Lichess. Asked as the app, a server that
     * can sends Lichess's answer back to the app ([LichessLinkStart.returnsTo] "app");
     * an older one sends it to the website.
     */
    suspend fun startLichessLink(): LichessLinkStart =
        check(client.post(url("/games/chess/link")) { parameter("return", "app") }).body()

    /** Finishes connecting, with what Lichess sent back. */
    suspend fun completeLichessLink(code: String, state: String) {
        send("POST", "/games/chess/link/complete", buildJsonObject {
            put("code", code)
            put("state", state)
        })
    }

    suspend fun unlinkLichess() { send("DELETE", "/games/chess/link") }

    suspend fun refreshLichessRatings() { send("POST", "/games/chess/ratings/refresh") }

    /** A member's Lichess account for their profile; [ApiException] 404 if they have none, or cannot be seen. */
    suspend fun chessMember(handle: String): ChessMember = get("/games/chess/members/${seg(handle)}")

    /** Whether other members see your games on your profile (ADR 0028). */
    suspend fun setGamesOnProfile(show: Boolean) {
        send("PUT", "/games/on-profile", buildJsonObject { put("show", show) })
    }

    /** Members who have connected Lichess, matching [query]. */
    suspend fun chessCandidates(query: String): List<ChessCandidate> =
        get<ChessCandidates>("/games/chess/opponents") { parameter("q", query) }.members

    /** [timeControl] is a [ChessTimeControl.id]; [color] 'random', 'white' or 'black'. */
    suspend fun challenge(handle: String, rated: Boolean, timeControl: String, color: String, openThread: Boolean): ChessChallenge =
        send("POST", "/games/chess/challenges", buildJsonObject {
            put("handle", handle)
            put("rated", rated)
            put("timeControl", timeControl)
            put("color", color)
            put("openThread", openThread)
        }).body()

    /** Makes the game on Lichess; the answer carries it. */
    suspend fun acceptChallenge(id: String): ChessChallenge = send("POST", "/games/chess/challenges/${seg(id)}/accept").body()

    suspend fun declineChallenge(id: String) { send("POST", "/games/chess/challenges/${seg(id)}/decline") }

    suspend fun cancelChallenge(id: String) { send("POST", "/games/chess/challenges/${seg(id)}/cancel") }

    /** Games being played that the member may watch. */
    suspend fun liveChessGames(): List<LiveChessGame> = get<LiveChessGames>("/games/chess/games/live").games

    /**
     * A game. With [after], the version the screen has: the server answers at once
     * with anything newer, else waits up to 25 seconds for the next change.
     *
     * The game screen gives up sooner on a late reply (ChessWait.kt). These limits are only
     * a backstop above the server's 25 seconds. The socket limit is set on purpose: OkHttp's
     * own default of 10 seconds cut every wait short on Android.
     */
    suspend fun chessGame(id: String, after: Long? = null): ChessGame = get("/games/chess/games/${seg(id)}") {
        if (after != null) {
            parameter("after", after)
            timeout {
                requestTimeoutMillis = 35_000
                socketTimeoutMillis = 35_000
            }
        }
    }

    /** A move by the player, in UCI ("e2e4", "e7e8q"); Lichess decides whether it is legal. */
    suspend fun chessMove(id: String, uci: String) {
        send("POST", "/games/chess/games/${seg(id)}/move", buildJsonObject { put("uci", uci) })
    }

    /** [answer] is 'offer', 'accept' or 'decline'. */
    suspend fun chessDraw(id: String, answer: String) {
        send("POST", "/games/chess/games/${seg(id)}/draw", buildJsonObject { put("answer", answer) })
    }

    suspend fun chessResign(id: String) { send("POST", "/games/chess/games/${seg(id)}/resign") }

    /** Before both players have moved: ends the game with no result. */
    suspend fun chessAbort(id: String) { send("POST", "/games/chess/games/${seg(id)}/abort") }

    // Trivia (phase 7): every route also answers 404 while the `trivia` flag is off for the member.

    /** Rounds live now, coming up and recently over. */
    suspend fun triviaList(): TriviaList = get("/games/trivia")

    /**
     * A round now, or with [after] (the version on screen) once something changes: the server
     * answers at once with anything newer, else when a question appears or closes, waiting at
     * most 25 seconds. [has] is the open question whose text is on screen ("" for none): a
     * question opening is not a new version, so without it a request that reaches the server
     * just after one opened would wait until it closed. [lobby] is the waiting room's
     * [TriviaLobby.stamp] on screen, if one is: a newer waiting room also answers at once.
     * Each of these requests also counts the member as waiting, before the round starts.
     *
     * The round screen gives up sooner on a late reply (TriviaWait.kt). These limits are only a
     * backstop above the server's 25 seconds. The socket limit is set on purpose: OkHttp's own
     * default of 10 seconds cut every wait short on Android.
     */
    suspend fun triviaRound(id: String, after: Long? = null, has: String? = null, lobby: Int? = null): TriviaRound = get("/games/trivia/rounds/${seg(id)}") {
        if (after != null) {
            parameter("after", after)
            if (has != null) parameter("has", has)
            timeout {
                requestTimeoutMillis = 35_000
                socketTimeoutMillis = 35_000
            }
        }
        if (lobby != null) parameter("lobby", lobby)
    }

    /**
     * Leaves the round's waiting room at once, so the others see it now rather than when this
     * phone stops asking (about 40 seconds). No body: the API refuses a JSON type with none.
     */
    suspend fun triviaLeave(id: String) { send("POST", "/games/trivia/rounds/${seg(id)}/leave") }

    /** One final answer: [choice] (a [TriviaChoice.id]) or [text]. The answer's time since the question appeared. */
    suspend fun triviaAnswer(round: String, question: String, choice: Int? = null, text: String? = null): TriviaAnswered =
        send("POST", "/games/trivia/rounds/${seg(round)}/questions/${seg(question)}/answer", buildJsonObject {
            if (choice != null) put("choice", choice)
            if (text != null) put("text", text)
        }).body()

    // Competitions

    /** Live and coming up, then recently finished; drafts only for site moderators. */
    suspend fun competitions(): CompetitionList = get("/games/competitions")

    suspend fun competition(id: String): Competition = get("/games/competitions/${seg(id)}")

    suspend fun enterCompetition(id: String) { send("POST", "/games/competitions/${seg(id)}/entry") }

    /** Points scored in it go too. */
    suspend fun withdrawFromCompetition(id: String) { send("DELETE", "/games/competitions/${seg(id)}/entry") }

    /** A community's Lichess team and its tournaments; [ApiException] 404 for a community with none to show, or Games off. */
    suspend fun chessTeam(slug: String): ChessTeam = get("/games/chess/teams/${seg(slug)}")

    // Find your set (ADR 0050 and 0051): every route answers 404 while the `findYourSet`
    // flag is off for the member, and 403 `adults_only` for a member under 18 or with no
    // date of birth. Refusals carry a `code` and the API's words for the member.

    /** Nigeria's states and LGAs, and the codes of the countries a school abroad can be in. */
    suspend fun schoolPlaces(): SchoolPlaces = get("/schools/places")

    /** At most 20 schools, best match first; 400 `search_too_wide` in Nigeria with no name, state or town. */
    suspend fun searchSchools(search: SchoolSearch): List<SchoolResult> = get<SchoolResults>("/schools/search") {
        parameter("country", search.country)
        search.state?.let { parameter("state", it) }
        search.lga?.let { parameter("lga", it) }
        search.town?.let { parameter("town", it) }
        search.year?.let { parameter("year", it) }
        search.q?.let { parameter("q", it) }
    }.schools

    /**
     * Adds a school that is not on the list yet, with the member's years at it. Until
     * [NewSchool.confirmNew], schools it may already be come back as
     * [AddSchoolAnswer.Matches] (the API's 409 `possible_duplicates`).
     */
    suspend fun addSchool(school: NewSchool): AddSchoolAnswer {
        val body = buildJsonObject {
            put("kind", school.kind)
            put("name", school.name)
            put("otherNames", buildJsonArray { for (name in school.otherNames) add(JsonPrimitive(name)) })
            put("place", buildJsonObject {
                put("country", school.country)
                put("state", school.state)
                put("lga", school.lga)
                put("town", school.town)
                put("landmark", school.landmark)
            })
            put("operating", school.operating)
            put("closedYear", school.closedYear)
            put("entry", buildJsonObject {
                put("startYear", school.entry.startYear)
                put("endYear", school.entry.endYear)
                put("leftEarly", school.entry.leftEarly)
                put("findable", school.entry.findable)
                put("onProfile", false)
                school.entry.knownAs?.let { put("knownAs", it) }
                school.entry.classOrCourse?.let { put("classOrCourse", it) }
                if (school.entry.sendSets) {
                    put("setYear", school.entry.setYear)
                    put("otherSetYear", school.entry.otherSetYear)
                }
            })
            put("confirmNew", school.confirmNew)
        }
        return try {
            AddSchoolAnswer.Added(send("POST", "/schools", body).body<AddedSchool>().slug)
        } catch (e: ApiException) {
            val matches = e.details?.get("matches")?.takeIf { e.code == "possible_duplicates" }
                ?.let { runCatching { json.decodeFromJsonElement(ListSerializer(SchoolResult.serializer()), it) }.getOrNull() }
            if (matches.isNullOrEmpty()) throw e
            AddSchoolAnswer.Matches(matches)
        }
    }

    /** A school's page; [ApiException] 404 with code `not_found` when there is no such school, and without one while Find your set is off. */
    suspend fun school(slug: String): SchoolPage = get("/schools/${seg(slug)}")

    /** The member's own schools, newest first. */
    suspend fun mySchools(): List<MySchool> = get<MySchools>("/me/schools").schools

    /** Adds a school that is already here to the member's, or changes their years or choices there. True when it was added. */
    suspend fun setSchoolEntry(slug: String, entry: SchoolEntry): Boolean {
        val body = buildJsonObject {
            put("startYear", entry.startYear)
            put("endYear", entry.endYear)
            put("leftEarly", entry.leftEarly)
            put("siteId", entry.siteId)
            put("findable", entry.findable)
            put("onProfile", false)
            // Who is who goes only when given: left out, the API keeps it as it is.
            entry.knownAs?.let { put("knownAs", it) }
            entry.classOrCourse?.let { put("classOrCourse", it) }
            // Your sets go only from the years form: left out, the API keeps them; null clears each.
            if (entry.sendSets) {
                put("setYear", entry.setYear)
                put("otherSetYear", entry.otherSetYear)
            }
        }
        val answer = send("PUT", "/me/schools/${seg(slug)}", body).body<JsonObject>()
        return (answer["added"] as? JsonPrimitive)?.booleanOrNull == true
    }

    /** Takes a school off the member's list; the school stays for everyone else. One already gone (404) is the same as done. */
    suspend fun removeSchool(slug: String) {
        try {
            send("DELETE", "/me/schools/${seg(slug)}")
        } catch (e: ApiException) {
            if (e.status != 404) throw e
        }
    }

    /**
     * A page of one list of people at one of the member's schools (ADR 0051). 403
     * `not_yours` or `only_me` while they cannot see them; 429 when too many were read.
     */
    suspend fun schoolPeople(slug: String, list: PeopleList, limit: Int = PEOPLE_PAGE_SIZE, cursor: String? = null): SchoolPeoplePage =
        get("/me/schools/${seg(slug)}/people") {
            parameter("list", list.key)
            page(cursor, limit)
        }

    /** "I don't know this person": hides [handle] from the member's lists at this school. 404 when they are not in them now. */
    suspend fun hideSchoolPerson(slug: String, handle: String) {
        send("POST", "/me/schools/${seg(slug)}/hidden", buildJsonObject { put("handle", handle) })
    }

    /** Shows [handle] in the member's lists at this school again, or everyone they hid there when null. */
    suspend fun showSchoolPeople(slug: String, handle: String? = null) {
        send("DELETE", "/me/schools/${seg(slug)}/hidden" + (handle?.let { "/${seg(it)}" } ?: ""))
    }

    // Circles (ADR 0053): a private place for each set and each whole school. Behind the
    // findYourSet flag like the rest of Find your set: 404 with no code while it is off.
    // A circle the member is not in answers 403 `not_in_circle`, the same as one that is
    // not there; one they left, `left_circle`; anyone under 18, `adults_only`.

    /** The member's circles, the ones they left included (to join again). */
    suspend fun circles(): List<Circle> = get<CircleList>("/circles").circles

    /** One of the member's circles, or why it cannot be shown. */
    suspend fun circle(id: String): CircleAnswer<Circle> = refusable { get<Circle>("/circles/${seg(id)}") }

    /** A page of a circle's posts, newest first, or why they cannot be shown. */
    suspend fun circlePosts(id: String, cursor: String? = null): CircleAnswer<FeedPage> =
        refusable { get<FeedPage>("/circles/${seg(id)}/posts") { page(cursor) } }

    /** A page of a circle's people (not the member), the newest to add the school first; [SchoolPeoplePage.total] on the first page. */
    suspend fun circlePeople(id: String, cursor: String? = null, limit: Int = PEOPLE_PAGE_SIZE): CircleAnswer<SchoolPeoplePage> =
        refusable { get<SchoolPeoplePage>("/circles/${seg(id)}/people") { page(cursor, limit) } }

    /** Leave this circle: its posts and people go away until [joinCircle]. 429 when done too often. */
    suspend fun leaveCircle(id: String) { send("POST", "/circles/${seg(id)}/leave") }

    /** Join again. */
    suspend fun joinCircle(id: String) { send("POST", "/circles/${seg(id)}/join") }

    /** Show in my Following feed, on or off. */
    suspend fun setCircleFollowing(id: String, on: Boolean) {
        send("PUT", "/circles/${seg(id)}/following", buildJsonObject { put("on", on) })
    }

    /** [call]'s answer, or the circle refusal it was refused with; any other failure is thrown. */
    private suspend fun <T> refusable(call: suspend () -> T): CircleAnswer<T> =
        try {
            CircleAnswer.Shown(call())
        } catch (e: ApiException) {
            val refusal = CircleRefusal.of(e.code)?.takeIf { e.status == 403 } ?: throw e
            CircleAnswer.Refused(refusal)
        }

    // Find your set, step 3 (ADR 0052): members correct the list of schools. Refusals
    // carry a `code` and the API's words: `not_yours`, `locked`, `merged`, `waiting`,
    // `decided`, `outdated`, `same_name`, `last_name`, `last_site`, `site_in_use`, …

    /** A school's history, newest first, 30 changes a page. */
    suspend fun schoolHistory(slug: String, cursor: String? = null): SchoolHistory = get("/schools/${seg(slug)}/changes") {
        cursor?.let { parameter("cursor", it) }
    }

    /** Suggests one change to a name, a place or the details: live at once when no other member could answer it, or waiting. */
    suspend fun suggestSchoolChange(slug: String, change: ChangeInput): SchoolChange {
        val body = buildJsonObject {
            when (change) {
                is ChangeInput.Name -> {
                    put("what", "name")
                    put("targetId", change.targetId)
                    val after = change.after
                    if (after == null) put("after", JsonNull) else put("after", buildJsonObject {
                        put("name", after.name)
                        put("shortForm", after.shortForm)
                        put("fromYear", after.fromYear)
                        put("toYear", after.toYear)
                    })
                }
                is ChangeInput.Site -> {
                    put("what", "site")
                    put("targetId", change.targetId)
                    val after = change.after
                    if (after == null) put("after", JsonNull) else put("after", buildJsonObject {
                        put("country", after.country)
                        put("state", after.state)
                        put("lga", after.lga)
                        put("town", after.town)
                        put("landmark", after.landmark)
                        put("fromYear", after.fromYear)
                        put("toYear", after.toYear)
                    })
                }
                is ChangeInput.Details -> {
                    put("what", "details")
                    put("after", buildJsonObject {
                        put("kind", change.kind)
                        put("openedYear", change.openedYear)
                        put("operating", change.operating)
                        put("closedYear", change.closedYear)
                    })
                }
            }
        }
        return send("POST", "/schools/${seg(slug)}/changes", body).body<ChangeAnswer>().change
    }

    /** "This is the same school as…": suggests merging the member's school [slug] with [other]. */
    suspend fun suggestSchoolMerge(slug: String, other: String): SchoolChange =
        send("POST", "/schools/${seg(slug)}/merge", buildJsonObject { put("with", other) }).body<ChangeAnswer>().change

    /** Yes or No to a waiting change; it may be decided at once. */
    suspend fun answerSchoolChange(id: String, yes: Boolean): SchoolChange =
        send("POST", "/schools/changes/${seg(id)}/vote", buildJsonObject { put("yes", yes) }).body<ChangeAnswer>().change

    /** The member who suggested a waiting change takes it back. */
    suspend fun withdrawSchoolChange(id: String): SchoolChange =
        send("POST", "/schools/changes/${seg(id)}/withdraw").body<ChangeAnswer>().change

    /** Suggests undoing a live change: a new change, which answers come to like any other. */
    suspend fun undoSchoolChange(id: String): SchoolChange =
        send("POST", "/schools/changes/${seg(id)}/undo").body<ChangeAnswer>().change

    /** Site moderators: undoes a live change at once, written to the moderation log with [note]. */
    suspend fun undoSchoolChangeNow(id: String, note: String): SchoolChange =
        send("POST", "/schools/changes/${seg(id)}/undo-now", buildJsonObject { put("note", note) }).body<ChangeAnswer>().change

    /** Site moderators: locks a school's details ([locked]) or unlocks them, with a note for the record. */
    suspend fun lockSchool(slug: String, locked: Boolean, note: String) {
        send("POST", "/schools/${seg(slug)}/${if (locked) "lock" else "unlock"}", buildJsonObject { put("note", note) })
    }

    /** Report this school, to site moderators: 409 `already_reported` while the member's last report is open. */
    suspend fun reportSchool(slug: String, reason: String, details: String) {
        send("POST", "/schools/${seg(slug)}/report", buildJsonObject {
            put("reason", reason)
            put("details", details)
        })
    }

    /** Changes and merges at the member's schools waiting for their answer: up to 20, oldest first. */
    suspend fun schoolQuestions(): List<SchoolChange> = get<ChangeList>("/me/schools/questions").changes

    /** "This isn't my school": back to the school a merge moved the member from. Answers that school's slug. */
    suspend fun notMySchool(slug: String): String =
        send("POST", "/me/schools/${seg(slug)}/not-mine").body<AddedSchool>().slug

    // Deleting the account (docs/adr/0016)

    suspend fun deletion(): Deletion = get("/me/deletion")

    /** [ApiException] with `reauth_required` when the member has not signed in within the last few minutes. */
    suspend fun requestDeletion(confirmHandle: String): Deletion =
        send("POST", "/me/deletion", buildJsonObject { put("confirmHandle", confirmHandle) }).body()

    suspend fun cancelDeletion() { send("DELETE", "/me/deletion") }

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            // A null where the app expects a value takes the field's default.
            coerceInputValues = true
            explicitNulls = false
        }
    }
}

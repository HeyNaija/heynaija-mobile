package ng.heynaija.app.platform

import androidx.compose.runtime.Composable
import coil3.ComponentRegistry

/** Small strings kept between launches. */
interface KeyValueStore {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

/**
 * What each platform gives the shared app: [secure] holds the session token
 * (the Android Keystore, the iOS Keychain); [settings] holds everything else.
 */
class Platform(
    val secure: KeyValueStore,
    val settings: KeyValueStore,
    /** A debug build: Settings offers the dev stack as a server. */
    val debug: Boolean,
    /** A Gist's sound; null where there is none (tests), and Gists then say they cannot play. */
    val gistAudio: GistAudioFactory? = null,
    /** Tells the system about the Gist the member is in: Android's notification, iOS's Now Playing. */
    val gistKeeper: GistKeeper? = null,
    /** Push notifications; null where there are none: an Android build without Firebase, tests. */
    val push: PushDevice? = null,
    /**
     * iOS's app store age check, which only Swift can call (iosApp's AgeRange.swift).
     * Android's needs the activity, so [rememberAgeSignals] makes it there instead.
     */
    val ageSignals: AgeSignals? = null,
    /**
     * Keno (ADR 0028 in the web repository), set by the build, never by the server.
     * Apple takes simulated gambling only from an organisation's developer account,
     * and HeyNaija's is an individual one for now, so Keno stays out of both apps
     * until it is an organisation's (owner, 13 and 15 November 2026). While this is
     * false the apps show no Keno card, board, scoring or link; the Game Score still
     * counts Keno XP earned on the web.
     */
    val keno: Boolean = false,
    /** The phone's own web browser, for pages the app has no screen for; null in tests. */
    val browser: WebBrowser? = null,
    /** Provider keys for GIF search and KLIPY resolution, supplied at build time. */
    val giphyApiKey: String = "",
    val klipyApiKey: String = "",
)

/**
 * The phone's own web browser, outside the app. The app claims every heynaija.ng
 * link (App Links on Android, Universal Links on iOS), so asking the system to
 * view one would hand it straight back here: this asks the browser by name.
 */
fun interface WebBrowser {
    /** Opens [url] in the browser; false when there is no browser to open it in. */
    fun open(url: String): Boolean
}

/** A picture chosen to post or to use as a profile photo, ready to upload. */
class PickedImage(
    val bytes: ByteArray,
    /** image/jpeg, image/png, image/webp or image/gif: what the API takes. */
    val contentType: String,
    val width: Int,
    val height: Int,
)

/**
 * Opens the system's photo picker for up to [max] pictures (1 for a profile
 * photo). Photos are turned into JPEG no larger than 2048 on their long edge, as
 * the web does before upload; a GIF is sent as it is.
 */
@Composable
expect fun rememberImagePicker(onPicked: (List<PickedImage>) -> Unit): (max: Int) -> Unit

/** The system's share sheet, for a post's link. */
@Composable
expect fun rememberShare(): (text: String) -> Unit

/** Registers platform image decoders (e.g. Android's AnimatedImageDecoder / GifDecoder for GIFs and WebPs). */
expect fun ComponentRegistry.Builder.configurePlatformDecoders()

/** Whether the platform can animate GIFs (true on Android; false on iOS until an animated decoder is added). */
expect val supportsGifAnimation: Boolean

/** Whether the platform can animate WebP files (true on Android 9+, false on Android 7-8 and iOS). */
expect val supportsAnimatedWebp: Boolean

/** Whether the device asks for reduced motion (e.g. Android's animator scale 0, iOS Reduce Motion). */
@Composable
expect fun rememberReducedMotion(): Boolean

/** What a clip is doing, as the platform's player says, in milliseconds. */
data class VideoState(
    /** Not paused: playing, or waiting for more to arrive to play. */
    val playing: Boolean = false,
    val ended: Boolean = false,
    val positionMs: Long = 0,
    /** 0 until the playlist says. */
    val durationMs: Long = 0,
    /** How far it has loaded from where it is. */
    val bufferedMs: Long = 0,
    val muted: Boolean = false,
    val waiting: Boolean = false,
    val failed: Boolean = false,
)

/**
 * One clip in the platform's own player (Media3's ExoPlayer, AVFoundation's
 * AVPlayer), without the platform's controls: HeyNaija draws its own, as the web
 * does (media/VideoPlayer.kt).
 */
interface VideoHandle {
    val state: androidx.compose.runtime.State<VideoState>
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setMuted(muted: Boolean)
}

/** A player for the HLS playlist [url], from [startMs], playing as soon as it can. It is let go when it leaves the composition. */
@Composable
expect fun rememberVideoHandle(url: String, startMs: Long): VideoHandle

/** The picture alone, letterboxed in black inside [modifier]. */
@Composable
expect fun VideoSurface(handle: VideoHandle, modifier: androidx.compose.ui.Modifier)

/**
 * A video chosen to post. It stays on the device and is read a part at a time
 * ([read]), so a clip of up to 1 GB never has to fit in memory.
 */
class PickedVideo(
    /** video/mp4, video/quicktime or video/webm. */
    val contentType: String,
    val bytes: Long,
    val durationMs: Long?,
    val width: Int,
    val height: Int,
    /** Its first frame as a JPEG, to show while it uploads. */
    val thumbnail: ByteArray?,
    /** [length] bytes from [offset]; blocking, so call it off the main thread. */
    val read: (offset: Long, length: Int) -> ByteArray,
)

/** Opens the system's picker for one video. */
@Composable
expect fun rememberVideoPicker(onPicked: (PickedVideo) -> Unit): () -> Unit

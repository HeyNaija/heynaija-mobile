package ng.heynaija.app.platform

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import android.view.accessibility.AccessibilityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.ComponentRegistry
import coil3.decode.BitmapFactoryDecoder
import coil3.decode.Decoder
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

fun androidPlatform(
    context: Context,
    debug: Boolean,
    push: (secure: KeyValueStore) -> PushDevice? = { null },
    gistKeeper: GistKeeper? = null,
): Platform {
    val secure = androidSecureStore(context)
    return Platform(
        secure = secure,
        settings = androidSettingsStore(context),
        debug = debug,
        gistAudio = LiveKitGistAudioFactory(context, debug),
        gistKeeper = gistKeeper,
        push = push(secure),
        browser = AndroidBrowser(context),
    )
}

actual fun ComponentRegistry.Builder.configurePlatformDecoders() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        add(AnimatedImageDecoder.Factory())
    } else {
        add(GifDecoder.Factory())
    }
}

actual fun stillDecoder(): Decoder.Factory = BitmapFactoryDecoder.Factory()

actual val supportsGifAnimation: Boolean = true

actual val supportsAnimatedWebp: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

@Composable
actual fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

@Composable
actual fun rememberScreenReader(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager }
    var on by remember { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** "Remove animations" is none at all: the fade keeps the phone's speed, so it is instant. */
actual val reducedMotionFade: CoroutineContext = EmptyCoroutineContext

/** The session token and the push key, encrypted by the Keystore; for push, which runs without the app. */
fun androidSecureStore(context: Context): KeyValueStore =
    KeystoreStore(context.getSharedPreferences("heynaija_secure", Context.MODE_PRIVATE))

fun androidSettingsStore(context: Context): KeyValueStore =
    PrefsStore(context.getSharedPreferences("heynaija", Context.MODE_PRIVATE))

private class PrefsStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun set(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
}

/**
 * Values encrypted with an AES key that never leaves the Android Keystore, and
 * stored as IV plus ciphertext. A value that cannot be read back (the key was
 * lost, say, after a restore to another phone) counts as missing.
 */
private class KeystoreStore(private val prefs: SharedPreferences) : KeyValueStore {
    private val alias = "heynaija_session"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    override fun get(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun set(key: String, value: String?) {
        if (value == null) {
            prefs.edit().remove(key).apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(key, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }
}

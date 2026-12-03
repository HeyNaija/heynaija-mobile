package ng.heynaija.app.platform

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.toArgb
import ng.heynaija.app.theme.DarkColors
import ng.heynaija.app.theme.LightColors
import ng.heynaija.app.theme.ThemeChoice

// AndroidX's own scrims for the navigation bar (EdgeToEdge.kt's DefaultLightScrim
// and DefaultDarkScrim, which it keeps internal), so the bar looks as it did with
// MainActivity's plain enableEdgeToEdge(). Android 7 to 9 draw them behind the
// navigation bar; Android 10 and later draw their own behind three-button navigation.
private val LightScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DarkScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * The status and navigation bars' icons for the app's theme, not the phone's:
 * MainActivity's enableEdgeToEdge() set them for the phone's, and this sets them
 * again whenever the theme changes. The window behind the app takes the theme's
 * ground too, for the moments it shows (rotating, the keyboard opening).
 * Material's sheets set their own window's bars from their colours, so they follow.
 */
@Composable
actual fun SystemTheme(choice: ThemeChoice, dark: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    DisposableEffect(activity, dark) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(LightScrim, DarkScrim) { dark },
        )
        activity.window.setBackgroundDrawable(ColorDrawable((if (dark) DarkColors else LightColors).bg.toArgb()))
        onDispose {}
    }
}

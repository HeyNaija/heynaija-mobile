package ng.heynaija.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import ng.heynaija.app.theme.ThemeChoice
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/**
 * The app's windows take the chosen style, as if the phone were set to it: the
 * status bar's icons, the keyboard, and the system's sheets and alerts (sharing,
 * the photo picker) follow it. System leaves the phone's own. Compose hears the
 * new style too, so isSystemInDarkTheme() inside the app gives the chosen theme.
 */
@Composable
actual fun SystemTheme(choice: ThemeChoice, dark: Boolean) {
    DisposableEffect(choice) {
        val style = when (choice) {
            ThemeChoice.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            ThemeChoice.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            ThemeChoice.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
        UIApplication.sharedApplication.connectedScenes.forEach { scene ->
            (scene as? UIWindowScene)?.windows?.forEach { (it as? UIWindow)?.overrideUserInterfaceStyle = style }
        }
        onDispose {}
    }
}

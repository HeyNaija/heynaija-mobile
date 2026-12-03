package ng.heynaija.app.platform

import androidx.compose.runtime.Composable
import ng.heynaija.app.theme.ThemeChoice

/**
 * Makes what the system draws around the app match its theme: the status bar's
 * and navigation bar's icons, and the window behind the app. [dark] is the theme
 * the app shows, from [choice] and the phone's own setting. Android sets the bars
 * for [dark]; iOS sets the window's style from [choice], which also gives the
 * keyboard and the system's own sheets the same theme.
 */
@Composable
expect fun SystemTheme(choice: ThemeChoice, dark: Boolean)

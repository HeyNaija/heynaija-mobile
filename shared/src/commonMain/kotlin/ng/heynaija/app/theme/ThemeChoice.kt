package ng.heynaija.app.theme

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ng.heynaija.app.platform.KeyValueStore

/**
 * The theme a member picks in Settings, with the web's options and words
 * (apps/web/app/ui/theme-switch.tsx): System follows the phone's own setting.
 */
enum class ThemeChoice(val key: String, val label: String) {
    System("system", "System"),
    Light("light", "Light"),
    Dark("dark", "Dark"),
    ;

    /** Whether the app is dark with this choice while the phone itself is dark ([systemDark]) or not. */
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }

    companion object {
        /** The choice stored as [key]: System when nothing is stored, or something this version does not know. */
        fun of(key: String?): ThemeChoice = entries.firstOrNull { it.key == key } ?: System
    }
}

/**
 * The theme choice, kept on this phone only, as the web keeps it in the browser:
 * it is not sent to the server, and signing out keeps it. System is the default
 * and is stored as nothing, so members who never chose see no change.
 */
class ThemeSetting(private val store: KeyValueStore) {
    private val _choice = MutableStateFlow(ThemeChoice.of(store.get(KEY)))
    val choice: StateFlow<ThemeChoice> = _choice.asStateFlow()

    fun choose(choice: ThemeChoice) {
        store.set(KEY, if (choice == ThemeChoice.System) null else choice.key)
        _choice.value = choice
    }

    companion object {
        const val KEY = "theme"
    }
}

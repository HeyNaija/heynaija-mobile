package ng.heynaija.app.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ng.heynaija.app.platform.KeyValueStore

/** The phone's settings store, in memory. */
private class MemoryStore(val values: MutableMap<String, String> = mutableMapOf()) : KeyValueStore {
    override fun get(key: String): String? = values[key]
    override fun set(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}

class ThemeChoiceTest {
    @Test
    fun systemFollowsThePhone() {
        assertFalse(ThemeChoice.System.isDark(systemDark = false))
        assertTrue(ThemeChoice.System.isDark(systemDark = true))
    }

    @Test
    fun lightAndDarkIgnoreThePhone() {
        for (phoneDark in listOf(false, true)) {
            assertFalse(ThemeChoice.Light.isDark(phoneDark))
            assertTrue(ThemeChoice.Dark.isDark(phoneDark))
        }
    }

    @Test
    fun optionsAndWordsAreTheWebs() {
        assertEquals(listOf("System", "Light", "Dark"), ThemeChoice.entries.map { it.label })
        assertEquals(listOf("system", "light", "dark"), ThemeChoice.entries.map { it.key })
    }

    @Test
    fun nothingStoredIsSystem() {
        assertEquals(ThemeChoice.System, ThemeSetting(MemoryStore()).choice.value)
    }

    @Test
    fun anUnknownValueIsSystem() {
        val store = MemoryStore(mutableMapOf(ThemeSetting.KEY to "sepia"))
        assertEquals(ThemeChoice.System, ThemeSetting(store).choice.value)
        assertEquals(ThemeChoice.System, ThemeChoice.of(""))
        // Keys are as stored: the web's values are lower case.
        assertEquals(ThemeChoice.System, ThemeChoice.of("Dark"))
    }

    @Test
    fun aChoiceIsKeptForTheNextLaunch() {
        val store = MemoryStore()
        val setting = ThemeSetting(store)
        setting.choose(ThemeChoice.Dark)
        assertEquals(ThemeChoice.Dark, setting.choice.value)
        assertEquals("dark", store.values[ThemeSetting.KEY])
        // The app opened again reads the same store.
        assertEquals(ThemeChoice.Dark, ThemeSetting(store).choice.value)

        setting.choose(ThemeChoice.Light)
        assertEquals(ThemeChoice.Light, ThemeSetting(store).choice.value)
    }

    @Test
    fun systemIsStoredAsNothing() {
        val store = MemoryStore(mutableMapOf(ThemeSetting.KEY to "light"))
        val setting = ThemeSetting(store)
        assertEquals(ThemeChoice.Light, setting.choice.value)
        setting.choose(ThemeChoice.System)
        assertEquals(ThemeChoice.System, setting.choice.value)
        assertNull(store.values[ThemeSetting.KEY])
        assertEquals(ThemeChoice.System, ThemeSetting(store).choice.value)
    }

    @Test
    fun itSharesTheStoreWithoutTouchingOtherSettings() {
        val store = MemoryStore(mutableMapOf("server" to "local", "feed" to "Following"))
        ThemeSetting(store).choose(ThemeChoice.Dark)
        assertEquals(mapOf("server" to "local", "feed" to "Following", "theme" to "dark"), store.values.toMap())
    }
}

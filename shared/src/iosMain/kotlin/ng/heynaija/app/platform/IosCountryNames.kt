package ng.heynaija.app.platform

import platform.Foundation.NSLocale
import platform.Foundation.localizedStringForCountryCode

/** Country names in English from `NSLocale`; a code it does not know has none. */
actual fun systemCountryNames(): CountryNames {
    val english = NSLocale(localeIdentifier = "en")
    return CountryNames { code ->
        english.localizedStringForCountryCode(code)?.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
    }
}

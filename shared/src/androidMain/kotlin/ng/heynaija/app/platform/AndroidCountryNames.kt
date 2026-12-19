package ng.heynaija.app.platform

import java.util.Locale

/** Country names in English from `java.util.Locale`; a code it does not know has none. */
actual fun systemCountryNames(): CountryNames = CountryNames { code ->
    runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
}

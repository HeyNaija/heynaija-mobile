package ng.heynaija.app.platform

/**
 * The names of countries from their ISO 3166 codes ("GH" is "Ghana"), in English,
 * as the phone knows them: what the web's `Intl.DisplayNames` gives it. For Find
 * your set's schools abroad (ADR 0050 in the web repository).
 */
fun interface CountryNames {
    /** The country's name, or null when the phone has none for [code]. */
    fun name(code: String): String?
}

/** The name of the country with [code], or the code itself when it has none, as the web's `countryName`. */
fun CountryNames.of(code: String): String = name(code)?.takeIf { it.isNotBlank() } ?: code

/** The platform's own: `java.util.Locale` on Android, `NSLocale` on iOS. */
expect fun systemCountryNames(): CountryNames

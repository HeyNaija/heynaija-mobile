package ng.heynaija.app.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The web app's colour tokens, by the same names (apps/web/app/globals.css).
 * Change them there first; this file follows.
 */
@Immutable
data class HeyNaijaColors(
    val dark: Boolean,
    /** The ground cards sit on. */
    val bg: Color,
    val surface: Color,
    /** Quiet fill for inputs and inset blocks. */
    val panel: Color,
    val ink: Color,
    /** Safe for small text. */
    val muted: Color,
    /** Decorative only: icons, dividers, large numerals. */
    val faint: Color,
    val line: Color,
    val lineStrong: Color,
    val accent: Color,
    val accentStrong: Color,
    val accentSoft: Color,
    val accentInk: Color,
    /** Headings on sage panels, and avatar initials. */
    val brandDeep: Color,
    val danger: Color,
    val dangerSoft: Color,
    /** Translucent scrims and light text/icons drawn over media overlays. */
    val scrim: Color,
    val scrimStrong: Color,
    val onScrim: Color,
    /** Behind a sheet or a dialog, over the screen it opened from: the web's `--modal-scrim`. */
    val modalScrim: Color = Color(0x7A070D0B),
    /** Avatar backgrounds, one per hash bucket. */
    val tones: List<Color>,
    /** Behind a product's photo on its link card, shown whole on white as shops show it (`.link-card.is-product`), in both themes. */
    val productGround: Color = Color.White,
) {
    /**
     * The colours for menus, sheets and dialogs. In dark they step up once more, since a shadow does not show on
     * black and a menu would melt into the card behind it; light needs no change. [Floating] gives them to a whole sheet.
     */
    val floating: HeyNaijaColors get() = if (dark) FloatingDarkColors else this
}

val LightColors = HeyNaijaColors(
    dark = false,
    bg = Color(0xFFF1F4F2),
    surface = Color(0xFFFFFFFF),
    panel = Color(0xFFF3F6F4),
    ink = Color(0xFF10212B),
    muted = Color(0xFF5C6B76),
    faint = Color(0xFF8A96A0),
    line = Color(0xFFE3E9E5),
    lineStrong = Color(0xFFD3DCD7),
    accent = Color(0xFF258153),
    accentStrong = Color(0xFF176541),
    accentSoft = Color(0xFFEAF4EE),
    accentInk = Color(0xFFFFFFFF),
    brandDeep = Color(0xFF123B30),
    danger = Color(0xFFB3261E),
    dangerSoft = Color(0xFFFBEDEC),
    scrim = Color(0xB8070D0B),
    scrimStrong = Color(0xD9070D0B),
    onScrim = Color(0xFFEEF4F0),
    tones = listOf(
        0xFFDCECE2, 0xFFE8EEE5, 0xFFEFE7D5, 0xFFEDDFD5, 0xFFE0E8ED, 0xFFE8E2ED, 0xFFEFDEE2, 0xFFDCEBE6,
    ).map { Color(it) },
)

/** A black page, and each layer lighter than the one under it: page, card, inset. The greys carry only a trace of green, as in light. */
val DarkColors = HeyNaijaColors(
    dark = true,
    bg = Color(0xFF000000),
    surface = Color(0xFF171B19),
    panel = Color(0xFF212624),
    ink = Color(0xFFF1F4F2),
    muted = Color(0xFFA3ADA8),
    faint = Color(0xFF75807A),
    line = Color(0xFF262C29),
    lineStrong = Color(0xFF3B443F),
    accent = Color(0xFF3FAE79),
    accentStrong = Color(0xFF7DD9AA),
    accentSoft = Color(0xFF16291F),
    accentInk = Color(0xFF06150D),
    brandDeep = Color(0xFFD6ECDF),
    danger = Color(0xFFFF8F85),
    dangerSoft = Color(0xFF3A1C1A),
    scrim = Color(0xB8070D0B),
    scrimStrong = Color(0xD9070D0B),
    onScrim = Color(0xFFEEF4F0),
    tones = listOf(
        0xFF1D3327, 0xFF263326, 0xFF383021, 0xFF3A2A22, 0xFF22303A, 0xFF2E2A3B, 0xFF3A242B, 0xFF1D3330,
    ).map { Color(it) },
)

/** Dark's colours for what floats over the screen ([HeyNaijaColors.floating]), as the web gives its menus and dialogs. */
private val FloatingDarkColors = DarkColors.copy(
    bg = Color(0xFF171B19),
    surface = Color(0xFF212624),
    panel = Color(0xFF2C322F),
    line = Color(0xFF343B37),
    lineStrong = Color(0xFF48524D),
    accentSoft = Color(0xFF1D3428),
)

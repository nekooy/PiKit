package pi.kit.mob.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs

/**
 * The accent's own roles, after [accentRoles] has derived them for one scheme.
 *
 * Kept beside the derivation rather than in `PiKitTheme` so the palette rules can be
 * tested on the JVM without composing the theme.
 */
internal data class AccentRoles(
    val primary: Color,
    val onPrimary: Color,
    val primaryVariant: Color,
    val onPrimaryVariant: Color,
    val disabledPrimary: Color,
    val disabledOnPrimary: Color,
    val disabledPrimaryButton: Color,
    val disabledOnPrimaryButton: Color,
    val disabledPrimarySlider: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val sliderKeyPoint: Color,
    val sliderKeyPointForeground: Color,
)

/**
 * One seed's accent roles for one scheme.
 *
 * ## The hue is the reader's, the perceived lightness is the library's
 *
 * The library's default light/dark pair is `#3482FF` / `#277AF7`. Its hue and
 * saturation set the preferred fill; the light and dark HSL lightness weights are
 * still 60% and 56%. HSL lightness alone is not perceived lightness, though: at the
 * blue's lightness a saturated teal measures luminance 0.686, green 0.456 and amber
 * 0.475, against the blue's 0.239 (light) and 0.211 (dark).
 *
 * Those brighter fills used to choose black through `inkOn`. Miuix paints `onPrimary`
 * into every filled accent control, so the same role that is the label of a primary
 * button is also the checked `Switch` thumb, the `Slider` knob and the `Checkbox`
 * tick: a bright teal, green or amber toggle grew a black circle on its right. The
 * same over-bright primary mixed into the light prompt bubble as a barely tinted
 * wash — contrast against the card 1.05, 1.10 and 1.10, where blue is 1.18.
 *
 * The primary fill is therefore capped at the luminance of the library's own primary
 * in the same scheme, which `Colors.primary` hands in before the copy. A hue already
 * at or below the ceiling keeps its preferred fill; a brighter one keeps its hue and
 * saturation and lowers HSL lightness until its relative luminance reaches the
 * ceiling. White `onPrimary` is then as legible as it is on the library's blue, no
 * filled control grows a black thumb or knob, and [promptFill] receives accents of one
 * visual weight so every hue colours the reader's bubble by the same rule.
 *
 * Containers are not filled controls: they stay at the palette's pale steps and keep
 * `inkOn`'s per-fill choice, because dark ink is the legible knockout on a light
 * container.
 */
internal fun accentRoles(
    seed: Color,
    dark: Boolean,
    primaryLuminanceCeiling: Float,
): AccentRoles {
    val (hue, sourceSaturation, _) = seed.toHsl()
    val saturation = sourceSaturation.coerceIn(0.45f, 0.85f)
    val primary = accentPrimary(hue, saturation, dark, primaryLuminanceCeiling)

    return if (dark) {
        val container = hsl(hue, saturation * 0.55f, 0.45f)
        AccentRoles(
            primary = primary,
            onPrimary = Color.White,
            primaryVariant = hsl(hue, saturation, 0.50f),
            onPrimaryVariant = hsl(hue, saturation * 0.45f, 0.80f),
            disabledPrimary = hsl(hue, saturation * 0.35f, 0.30f),
            disabledOnPrimary = hsl(hue, saturation * 0.25f, 0.50f),
            disabledPrimaryButton = hsl(hue, saturation * 0.35f, 0.30f),
            disabledOnPrimaryButton = hsl(hue, saturation * 0.25f, 0.55f),
            disabledPrimarySlider = hsl(hue, saturation * 0.35f, 0.38f),
            primaryContainer = container,
            onPrimaryContainer = inkOn(container),
            tertiaryContainer = hsl(hue, saturation * 0.45f, 0.26f),
            onTertiaryContainer = hsl(hue, saturation * 0.70f, 0.78f),
            sliderKeyPoint = primary.copy(alpha = 0.50f),
            sliderKeyPointForeground = primary,
        )
    } else {
        val container = hsl(hue, saturation * 0.70f, 0.68f)
        AccentRoles(
            primary = primary,
            onPrimary = Color.White,
            primaryVariant = primary,
            onPrimaryVariant = hsl(hue, saturation * 0.35f, 0.84f),
            disabledPrimary = hsl(hue, saturation * 0.40f, 0.88f),
            disabledOnPrimary = hsl(hue, saturation * 0.20f, 0.96f),
            disabledPrimaryButton = hsl(hue, saturation * 0.40f, 0.88f),
            disabledOnPrimaryButton = hsl(hue, saturation * 0.30f, 0.72f),
            disabledPrimarySlider = hsl(hue, saturation * 0.40f, 0.82f),
            primaryContainer = container,
            onPrimaryContainer = inkOn(container),
            tertiaryContainer = hsl(hue, saturation * 0.45f, 0.94f),
            onTertiaryContainer = hsl(hue, saturation * 0.85f, 0.42f),
            sliderKeyPoint = primary.copy(alpha = 0.30f),
            sliderKeyPointForeground = primary,
        )
    }
}

/**
 * The accent fill: the library's preferred HSL lightness when that already fits under
 * [luminanceCeiling], otherwise the highest lightness at the same hue and saturation
 * that does. The bisection stays in floating-point colour space, so no palette literal
 * is introduced for any hue.
 */
private fun accentPrimary(
    hue: Float,
    saturation: Float,
    dark: Boolean,
    luminanceCeiling: Float,
): Color {
    // The library's own light/dark weights: #3482FF is L60, #277AF7 is L56.
    val preferredLightness = if (dark) 0.56f else 0.60f
    val preferred = hsl(hue, saturation, preferredLightness)
    if (preferred.luminance() <= luminanceCeiling) return preferred
    var low = 0f
    var high = preferredLightness
    repeat(24) {
        val mid = (low + high) / 2f
        if (hsl(hue, saturation, mid).luminance() > luminanceCeiling) {
            high = mid
        } else {
            low = mid
        }
    }
    return hsl(hue, saturation, low)
}

/** The ink a pale accent container carries; see [accentRoles]'s KDoc. */
private fun inkOn(background: Color): Color =
    if (background.luminance() > 0.35f) Color.Black else Color.White

/** One colour's hue, saturation and lightness, the inputs an accent keeps. */
private fun Color.toHsl(): Triple<Float, Float, Float> {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val lightness = (max + min) / 2f
    val delta = max - min
    if (delta == 0f) return Triple(0f, 0f, lightness)
    val saturation = delta / (1f - abs(2f * lightness - 1f))
    val hue = when (max) {
        red -> 60f * (((green - blue) / delta) % 6f)
        green -> 60f * (((blue - red) / delta) + 2f)
        else -> 60f * (((red - green) / delta) + 4f)
    }
    return Triple(if (hue < 0f) hue + 360f else hue, saturation.coerceIn(0f, 1f), lightness)
}

/** The inverse of [toHsl]. */
private fun hsl(hue: Float, saturation: Float, lightness: Float): Color {
    val chroma = (1f - abs(2f * lightness - 1f)) * saturation
    val sector = (((hue % 360f) + 360f) % 360f) / 60f
    val second = chroma * (1f - abs(sector % 2f - 1f))
    val (r, g, b) = when (sector.toInt()) {
        0 -> Triple(chroma, second, 0f)
        1 -> Triple(second, chroma, 0f)
        2 -> Triple(0f, chroma, second)
        3 -> Triple(0f, second, chroma)
        4 -> Triple(second, 0f, chroma)
        else -> Triple(chroma, 0f, second)
    }
    val match = lightness - chroma / 2f
    return Color(r + match, g + match, b + match, 1f)
}

/**
 * The fill behind the reader's own message: the accent mixed into the card colour.
 *
 * 16% of the accent into the light card and 34% into the dark card are one visual
 * weight on each ground. Because [accentRoles] gives every hue the same perceived
 * lightness as the library's blue, the mix also has the same weight for every accent:
 * its contrast against the card stays between 1.18 and 1.23 in the light scheme and
 * 1.33 and 1.52 in the dark, while the answer's `onSurface` ink stays near 16:1 light
 * and 9:1 dark on the result. The accent has to be a fill mixed into the card, not a
 * translucent wash over the page, because the dark page is black: 14% of `#277AF7`
 * over black is `#061122`, a shade that vanishes beside the card.
 */
internal fun promptFill(base: Color, accent: Color): Color {
    val share = if (base.luminance() < DARK_BASE_LUMINANCE) {
        PROMPT_SHARE_DARK
    } else {
        PROMPT_SHARE_LIGHT
    }
    return lerp(base, accent, share)
}

/**
 * How much of the accent the reader's own message is mixed into the card colour.
 *
 * The shares are one idea rather than two settings: the same *visual* weight on a white
 * base and on a near-black one. At the library's accent luminance, 16% into `#F7F7F7`
 * lands around `#D8E6FB` for blue, and 34% into `#242424` around `#2A4166`.
 */
private const val PROMPT_SHARE_LIGHT = 0.16f
private const val PROMPT_SHARE_DARK = 0.34f

/**
 * Where a base counts as dark, for the two shares above.
 *
 * 0.2 is between the light scheme's card (`#F7F7F7`, luminance 0.93) and page
 * (`#F0F0F0`, 0.87) on one side, and the dark scheme's `#242424` card (0.017) on the
 * other — no base the palette offers is near the boundary, so this tests *which
 * scheme* rather than a taste threshold.
 */
internal const val DARK_BASE_LUMINANCE = 0.2f

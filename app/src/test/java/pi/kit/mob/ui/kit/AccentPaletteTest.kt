package pi.kit.mob.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pi.kit.mob.data.AccentColor

/**
 * The accent's measured weight across schemes and hues.
 *
 * Miuix paints `onPrimary` into a filled Button's label, a checked Switch's thumb, a
 * Slider's knob and a Checkbox's tick. A bright teal, green or amber fill once made
 * that role black, so an enabled toggle showed a black circle on its right; the same
 * over-bright fill mixed into the user's light bubble as almost no tint at all. These
 * cases pin the two properties that prevent both: the fill carries white ink exactly as
 * well as the library's blue, and the light/dark prompt fill is tinted at least as
 * strongly as the default-blue prompt on its card.
 */
class AccentPaletteTest {

    private val libraryLightBlue = Color(0xFF3482FF)
    private val libraryDarkBlue = Color(0xFF277AF7)
    private val lightCard = Color(0xFFF7F7F7)
    private val darkCard = Color(0xFF242424)
    private val darkInk = Color(0xFFF2F2F2)
    private val brightAccents = listOf(AccentColor.TEAL, AccentColor.GREEN, AccentColor.AMBER)

    @Test
    fun `every derived accent keeps a white switch thumb and slider knob`() {
        for (dark in listOf(false, true)) {
            val ceiling = ceilingOf(dark)
            for (accent in AccentColor.entries.filter { it != AccentColor.BLUE }) {
                val roles = accentRoles(accent.seed, dark, ceiling)
                assertEquals("$accent dark=$dark onPrimary", Color.White, roles.onPrimary)
                assertTrue(
                    "$accent dark=$dark white contrast " +
                        "${contrast(roles.primary, Color.White)} below the library blue's",
                    contrast(roles.primary, Color.White) >=
                        contrast(if (dark) libraryDarkBlue else libraryLightBlue, Color.White) - 0.01f,
                )
            }
        }
    }

    @Test
    fun `every accent fill stays at or below the library blue's luminance`() {
        for (dark in listOf(false, true)) {
            val ceiling = ceilingOf(dark)
            for (accent in AccentColor.entries.filter { it != AccentColor.BLUE }) {
                val roles = accentRoles(accent.seed, dark, ceiling)
                assertTrue(
                    "$accent dark=$dark primary luminance ${roles.primary.luminance()} above $ceiling",
                    roles.primary.luminance() <= ceiling + 0.0001f,
                )
            }
        }
    }

    @Test
    fun `teal green and amber tint the user bubble as strongly as blue in both schemes`() {
        for (dark in listOf(false, true)) {
            val base = if (dark) darkCard else lightCard
            val ink = if (dark) darkInk else Color.Black
            val ceiling = ceilingOf(dark)
            val libraryBlue = if (dark) libraryDarkBlue else libraryLightBlue
            val baseline = contrast(promptFill(base, libraryBlue), base)
            for (accent in brightAccents) {
                val primary = accentRoles(accent.seed, dark, ceiling).primary
                val bubble = promptFill(base, primary)
                val cardContrast = contrast(bubble, base)
                assertTrue(
                    "$accent dark=$dark bubble $bubble contrast $cardContrast below blue's $baseline",
                    cardContrast >= baseline * 0.98f,
                )
                assertTrue(
                    "$accent dark=$dark text on $bubble contrast ${contrast(bubble, ink)}",
                    contrast(bubble, ink) >= 7f,
                )
            }
        }
    }

    @Test
    fun `bright accents are capped to the measured fills`() {
        val expected = mapOf(
            (AccentColor.TEAL to false) to 0xFF0C9688.toInt(),
            (AccentColor.TEAL to true) to 0xFF0C8E81.toInt(),
            (AccentColor.GREEN to false) to 0xFF38983D.toInt(),
            (AccentColor.GREEN to true) to 0xFF35903A.toInt(),
            (AccentColor.AMBER to false) to 0xFFBD760F.toInt(),
            (AccentColor.AMBER to true) to 0xFFB1700E.toInt(),
        )
        for ((case, argb) in expected) {
            val (accent, dark) = case
            val roles = accentRoles(accent.seed, dark, ceilingOf(dark))
            assertEquals("$accent dark=$dark fill", argb, roles.primary.toArgb())
        }
    }

    @Test
    fun `the accent family keeps the measured prompt fills`() {
        val expected = listOf(
            Triple(libraryLightBlue, lightCard, 0xFFD8E6FB.toInt()),
            Triple(libraryDarkBlue, darkCard, 0xFF2A4166.toInt()),
            Triple(accentRoles(AccentColor.TEAL.seed, false, ceilingOf(false)).primary, lightCard, 0xFFD8E7E5.toInt()),
            Triple(accentRoles(AccentColor.TEAL.seed, true, ceilingOf(true)).primary, darkCard, 0xFF2A4641.toInt()),
            Triple(accentRoles(AccentColor.GREEN.seed, false, ceilingOf(false)).primary, lightCard, 0xFFDAE8D9.toInt()),
            Triple(accentRoles(AccentColor.GREEN.seed, true, ceilingOf(true)).primary, darkCard, 0xFF2E472E.toInt()),
            Triple(accentRoles(AccentColor.AMBER.seed, false, ceilingOf(false)).primary, lightCard, 0xFFEFE2D6.toInt()),
            Triple(accentRoles(AccentColor.AMBER.seed, true, ceilingOf(true)).primary, darkCard, 0xFF513D28.toInt()),
        )
        for ((primary, base, argb) in expected) {
            assertEquals(
                "prompt fill of $primary on $base",
                argb,
                promptFill(base, primary).toArgb(),
            )
        }
    }

    private fun ceilingOf(dark: Boolean): Float =
        (if (dark) libraryDarkBlue else libraryLightBlue).luminance()

    private fun contrast(a: Color, b: Color): Float {
        val high = maxOf(a.luminance(), b.luminance())
        val low = minOf(a.luminance(), b.luminance())
        return (high + 0.05f) / (low + 0.05f)
    }
}

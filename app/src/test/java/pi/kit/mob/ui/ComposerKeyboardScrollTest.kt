package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The composer foot and the reverse transcript viewport's keyboard lift.
 *
 * Both edges of the composer use [composerFootPx]. The transcript keeps its resting
 * padding and height and moves its placement by [transcriptKeyboardLiftPx], so its
 * content bottom and the composer's top stay one constant apart for every inset
 * value, including a reversal in the middle of an animation.
 */
class ComposerKeyboardScrollTest {

    private val bars = 48
    private val air = 24
    private val keyboard = 622

    private fun foot(ime: Int) = composerFootPx(imePx = ime, barsPx = bars, airPx = air)

    private fun lift(ime: Int, liftByIme: Boolean = true) =
        transcriptKeyboardLiftPx(imePx = ime, barsPx = bars, liftByIme = liftByIme)

    @Test
    fun `the bars inset and the air are one foot`() {
        assertEquals(72, foot(0))
        assertEquals(72, foot(10))
        assertEquals(646, foot(keyboard))
    }

    @Test
    fun `the lift is the keyboard rise above the navigation strip`() {
        assertEquals(0, lift(0))
        assertEquals(0, lift(20))
        assertEquals(0, lift(bars))
        assertEquals(96, lift(144))
        assertEquals(574, lift(keyboard))
        assertEquals(286, lift(334))
    }

    @Test
    fun `the lift and the resting foot compose to the live foot`() {
        // This is the geometric invariant that keeps the transcript tail one
        // TRANSCRIPT_TAIL_SPACE above the composer for every reported inset.
        for (ime in listOf(0, 1, 5, 10, 20, 32, 48, 94, 125, 144, 334, 500, keyboard)) {
            assertEquals(foot(ime), foot(0) + lift(ime))
        }
    }

    @Test
    fun `every frame of open and close is locked to its own inset`() {
        val opening = listOf(0, 32, 94, 144, 300, 500, keyboard)
        val closing = listOf(keyboard, 500, 300, 144, 94, 32, 10, 1, 0)
        for (ime in opening + closing) {
            assertEquals((ime - bars).coerceAtLeast(0), lift(ime))
      }
    }

    @Test
    fun `a keyboard shorter than the navigation strip does not move the list`() {
        assertEquals(0, lift(20))
        assertEquals(0, lift(48))
        assertEquals(20, lift(68))
    }

    @Test
    fun `the lift is layout phase and can be suppressed behind the history panel`() {
        // The drawer covers the chat page while it is open; the platform may still
        // report a closing IME underneath it. The page must not translate that move.
        assertEquals(0, lift(keyboard, liftByIme = false))
        assertEquals(0, transcriptKeyboardLiftPx(622, 48, liftByIme = false))
    }
}

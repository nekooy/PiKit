package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The keyboard's two insets and the transcript's visual position.
 *
 * The composer band and the transcript share one foot; the transcript stays laid out at
 * the smaller foot while the keyboard animates and floats on its graphics layer by the
 * difference between that layout and the frame's keyboard position. These cases pin the
 * committed-foot rule and the old per-frame visible trajectory: opening stays on the
 * closed layout and commits only at the target, closing uses the smaller layout at once,
 * and a reversal keeps that smaller layout until the new target is reached.
 */
class ComposerKeyboardFloatTest {

    private val bars = 48
    private val air = 24
    private val keyboard = 622

    private fun foot(ime: Int) = composerFootPx(imePx = ime, barsPx = bars, airPx = air)

    @Test
    fun `settled keyboard has no float offset`() {
        assertEquals(0f, transcriptFloatOffsetPx(foot(0), foot(0)), 0f)
        assertEquals(0f, transcriptFloatOffsetPx(foot(keyboard), foot(keyboard)), 0f)
    }

    @Test
    fun `the bars inset and the air are one foot`() {
        assertEquals(72, foot(0))
        assertEquals(72, foot(10))
        assertEquals(646, foot(keyboard))
    }

    @Test
    fun `opening keeps the closed layout until the keyboard reaches its target`() {
        // Mid-open the list is still laid out with its closed padding and floats up only
        // as far as the keyboard has risen, so every old row is still drawn.
        assertEquals(72, nextTranscriptLayoutFootPx(foot(0), foot(keyboard), foot(144)))
        assertEquals(-96f, transcriptFloatOffsetPx(foot(0), foot(144)), 0f)
        assertEquals(72, nextTranscriptLayoutFootPx(foot(0), foot(keyboard), foot(268)))
        assertEquals(-220f, transcriptFloatOffsetPx(foot(0), foot(268)), 0f)
    }

    @Test
    fun `opening commits the taller foot and its end scroll in one frame`() {
        // At the target the closed layout translated by the full rise lands exactly on
        // the scrolled end of the new layout; committing then has nothing to jump.
        val committed = nextTranscriptLayoutFootPx(foot(0), foot(keyboard), foot(keyboard))
        assertEquals(646, committed)
        assertEquals(
            (foot(0) - foot(keyboard)).toFloat(),
            transcriptFloatOffsetPx(foot(0), foot(keyboard)),
            0f,
        )
        assertEquals(0f, transcriptFloatOffsetPx(committed, foot(keyboard)), 0f)
    }

    @Test
    fun `closing lays out at the smaller foot immediately and floats to the old position`() {
        // The closed layout holds every row; lifting it by the keyboard rise matches the
        // open frame, then the float travels down with the keyboard to rest.
        val committed = nextTranscriptLayoutFootPx(foot(keyboard), foot(0), foot(598))
        assertEquals(foot(0), committed)
        val openOffset = (foot(0) - foot(keyboard)).toFloat()
        val closingOffset = transcriptFloatOffsetPx(committed, foot(598))
        assertEquals(-550f, closingOffset, 0f)
        assertEquals(24f, closingOffset - openOffset, 0f)
        assertEquals(0f, transcriptFloatOffsetPx(foot(0), foot(0)), 0f)
    }

    @Test
    fun `a reversal during the transition stays on the smaller layout until it settles`() {
        // Closing already committed the closed foot; reopening must not jump to the
        // taller foot early, and must reach it when the live inset gets there.
        assertEquals(foot(0), nextTranscriptLayoutFootPx(foot(0), foot(keyboard), foot(300)))
        assertEquals(foot(keyboard), nextTranscriptLayoutFootPx(foot(0), foot(keyboard), foot(keyboard)))
    }

    @Test
    fun `a settled keyboard leaves the committed foot unchanged`() {
        assertEquals(646, nextTranscriptLayoutFootPx(foot(keyboard), foot(keyboard), foot(keyboard)))
        assertEquals(72, nextTranscriptLayoutFootPx(foot(0), foot(0), foot(0)))
    }

    @Test
    fun `drawer ignores the keyboard it does not own`() {
        val layout = composerFootPx(imePx = 0, barsPx = bars, airPx = air)
        val current = composerFootPx(imePx = 0, barsPx = bars, airPx = air)
        assertEquals(0f, transcriptFloatOffsetPx(layout, current), 0f)
    }
}

package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The keyboard's two insets and the transcript's visual position.
 *
 * The composer band and the transcript share one foot; the transcript is laid out at the
 * animation's target and floated on its graphics layer by the difference between that
 * layout and the frame's keyboard position. These cases pin the old per-frame trajectory:
 * an opening frame before the relayout lands, the frame after it lands, and a closing frame.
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
    fun `opening frame before relayout floats up only as far as the keyboard has risen`() {
        val offset = transcriptFloatOffsetPx(layoutFootPx = foot(0), currentFootPx = foot(144))
        assertEquals(-96f, offset, 0f)
    }

    @Test
    fun `opening frame after relayout keeps the same visible position`() {
        // The target layout moved the content up 574 px; the layer returns 354 px of it.
        val contentShift = -(foot(keyboard) - foot(0))
        val offset = transcriptFloatOffsetPx(
            layoutFootPx = foot(keyboard),
            currentFootPx = foot(268),
        )
        assertEquals(-220f, contentShift + offset, 0f)
    }

    @Test
    fun `closing frame after relayout follows the keyboard back down`() {
        // Closed layout is 574 px below the open one; at ime 598 the float lifts it 550 px,
        // leaving the 24 px of downward travel the open frame had already made.
        val contentShift = foot(keyboard) - foot(0)
        val offset = transcriptFloatOffsetPx(
            layoutFootPx = foot(0),
            currentFootPx = foot(598),
        )
        assertEquals(24f, contentShift + offset, 0f)
    }

    @Test
    fun `drawer ignores the keyboard it does not own`() {
        val layout = composerFootPx(imePx = 0, barsPx = bars, airPx = air)
        val current = composerFootPx(imePx = 0, barsPx = bars, airPx = air)
        assertEquals(0f, transcriptFloatOffsetPx(layout, current), 0f)
    }
}

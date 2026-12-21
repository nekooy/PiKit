package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The keyboard's foot and the transcript's scroll through it.
 *
 * The composer band and the transcript share one foot; the transcript's content
 * padding reserves the keyboard's destination for the whole gesture, and the list
 * itself consumes the live rise as scroll. These cases pin the reserved-foot rule
 * and the scroll distance: the reservation rises to the target at once, is released
 * only when the keyboard is fully back at rest, and the distance is the live rise
 * above the resting foot.
 */
class ComposerKeyboardScrollTest {

    private val bars = 48
    private val air = 24
    private val keyboard = 622

    private fun foot(ime: Int) = composerFootPx(imePx = ime, barsPx = bars, airPx = air)

    @Test
    fun `the bars inset and the air are one foot`() {
        assertEquals(72, foot(0))
        assertEquals(72, foot(10))
        assertEquals(646, foot(keyboard))
    }

    @Test
    fun `the reservation rises to the keyboard target at the first animated step`() {
        // The list can only scroll while its range is there, so the range is
        // raised to the destination before the live inset gets there.
        assertEquals(646, nextTranscriptReserveFootPx(72, 646, 72, 72))
        assertEquals(646, nextTranscriptReserveFootPx(72, 646, 144, 72))
    }

    @Test
    fun `the reservation holds during the opening and is released at the end of the close`() {
        assertEquals(646, nextTranscriptReserveFootPx(646, 646, 646, 72))
        assertEquals(646, nextTranscriptReserveFootPx(646, 72, 598, 72))
        assertEquals(646, nextTranscriptReserveFootPx(646, 72, 73, 72))
        assertEquals(72, nextTranscriptReserveFootPx(646, 72, 72, 72))
    }

    @Test
    fun `a reversal during the transition keeps the reserved range`() {
        assertEquals(646, nextTranscriptReserveFootPx(646, 646, 144, 72))
        assertEquals(646, nextTranscriptReserveFootPx(646, 646, 646, 72))
    }

    @Test
    fun `a settled keyboard leaves the reserved foot unchanged`() {
        assertEquals(646, nextTranscriptReserveFootPx(646, 646, 646, 72))
        assertEquals(72, nextTranscriptReserveFootPx(72, 72, 72, 72))
    }

    @Test
    fun `the scroll distance is the live foot above the resting foot`() {
        assertEquals(0, transcriptKeyboardScrollPx(foot(0), foot(0)))
        assertEquals(0, transcriptKeyboardScrollPx(foot(10), foot(0)))
        assertEquals(96, transcriptKeyboardScrollPx(foot(144), foot(0)))
        assertEquals(574, transcriptKeyboardScrollPx(foot(keyboard), foot(0)))
    }

    @Test
    fun `a shorter keyboard rise asks for a shorter scroll`() {
        assertEquals(286, transcriptKeyboardScrollPx(foot(334), foot(0)))
        assertEquals(0, transcriptKeyboardScrollPx(20, 72))
    }
}

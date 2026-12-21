package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The keyboard's foot and the transcript's scroll through it.
 *
 * The composer band and the transcript share one foot; the transcript's content
 * padding reserves the keyboard's destination for the whole gesture, and the list
 * itself keeps its tail on the keyboard's edge. These cases pin the reserved-foot
 * rule and the scroll arithmetic: the reservation rises to the target at once, is
 * released only when the keyboard is fully back at rest, and the scroll is the
 * frame-to-frame difference of the live foot — taken against a reading that is
 * kept on every frame, following or not.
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
    fun `the live rise above the resting foot is the gate's reading`() {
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

    @Test
    fun `an opening at the tail turns each frame's rise into the scroll step`() {
        val tracker = TranscriptKeyboardScrollTracker()
        // The first reading only seeds the previous value: nothing is owed yet.
        assertEquals(0, tracker.onFrame(foot(0), following = true, scrolling = false))
        assertEquals(foot(144) - foot(0), tracker.onFrame(foot(144), true, false))
        assertEquals(foot(300) - foot(144), tracker.onFrame(foot(300), true, false))
        assertEquals(foot(keyboard) - foot(300), tracker.onFrame(foot(keyboard), true, false))
        // …and the sum is the whole rise, frame by frame.
        assertEquals(574, foot(keyboard) - foot(0))
    }

    @Test
    fun `a reader who reaches the tail under an open keyboard owes no scroll`() {
        val tracker = TranscriptKeyboardScrollTracker()
        // The keyboard opens while the reader is reading mid-history: every reading
        // is still taken, but the deltas are not spent.
        assertEquals(0, tracker.onFrame(foot(0), following = false, scrolling = false))
        assertEquals(0, tracker.onFrame(foot(300), false, false))
        assertEquals(0, tracker.onFrame(foot(keyboard), false, false))
        // At the tail, following turns on with no change in the live foot: the next
        // call sees that same number and owes nothing (the old counter read 574).
        assertEquals(0, tracker.onFrame(foot(keyboard), true, false))
        // The first close frame pulls the tail down by exactly this frame's fall.
        assertEquals(foot(500) - foot(keyboard), tracker.onFrame(foot(500), true, false))
    }

    @Test
    fun `the previous reading survives a frame that was not allowed to scroll`() {
        val tracker = TranscriptKeyboardScrollTracker()
        assertEquals(0, tracker.onFrame(foot(0), following = true, scrolling = true))
        assertEquals(foot(300) - foot(0), tracker.onFrame(foot(300), true, false))
        // A reader's own scroll in progress still updates the reading, not the scroll.
        assertEquals(0, tracker.onFrame(foot(keyboard), true, true))
        assertEquals(foot(500) - foot(keyboard), tracker.onFrame(foot(500), true, false))
    }
}

package pi.kit.mob.ui.kit

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The glass mode switch's pointer-to-tab geometry.
 *
 * During a drag the hovered tab is passed to Miuix's `GlassSegmentedTabRow` as its
 * `selectedIndex` so the label ink follows the accent indicator. The library computes
 * that index from the padded track's width and the gap between tabs; these cases pin the
 * same boundary, because a helper that used half the outer width would flip the label
 * at the wrong moment and re-create the defect it exists to prevent.
 */
class PiModeSwitchIndexTest {

    @Test
    fun `two tabs split at the end of the first slot plus the gap`() {
        // 206px inner track, 8px gap: each slot is 99px, so the boundary is 107px —
        // not the 103px half of the track.
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 0f, trackWidthPx = 206f, gapPx = 8f))
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 106.9f, trackWidthPx = 206f, gapPx = 8f))
        assertEquals(1, glassSegmentedTabIndexAt(xPx = 107f, trackWidthPx = 206f, gapPx = 8f))
        assertEquals(1, glassSegmentedTabIndexAt(xPx = 206f, trackWidthPx = 206f, gapPx = 8f))
    }

    @Test
    fun `a pointer outside the track clamps to the nearest tab`() {
        assertEquals(0, glassSegmentedTabIndexAt(xPx = -40f, trackWidthPx = 206f, gapPx = 8f))
        assertEquals(1, glassSegmentedTabIndexAt(xPx = 900f, trackWidthPx = 206f, gapPx = 8f))
    }

    @Test
    fun `rtl mirrors the pointer about the track`() {
        assertEquals(1, glassSegmentedTabIndexAt(xPx = 98.9f, trackWidthPx = 206f, gapPx = 8f, rtl = true))
        assertEquals(1, glassSegmentedTabIndexAt(xPx = 99f, trackWidthPx = 206f, gapPx = 8f, rtl = true))
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 99.1f, trackWidthPx = 206f, gapPx = 8f, rtl = true))
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 206f, trackWidthPx = 206f, gapPx = 8f, rtl = true))
    }

    @Test
    fun `three tabs cross at each slot boundary`() {
        // 314px track, 8px gaps: slot = 99.333px, step = 107.333px.
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 107.3f, trackWidthPx = 314f, gapPx = 8f, tabCount = 3))
        assertEquals(1, glassSegmentedTabIndexAt(xPx = 107.4f, trackWidthPx = 314f, gapPx = 8f, tabCount = 3))
        assertEquals(1, glassSegmentedTabIndexAt(xPx = 214.6f, trackWidthPx = 314f, gapPx = 8f, tabCount = 3))
        assertEquals(2, glassSegmentedTabIndexAt(xPx = 214.7f, trackWidthPx = 314f, gapPx = 8f, tabCount = 3))
    }

    @Test
    fun `a track too narrow for its slots answers the first tab without dividing by zero`() {
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 10f, trackWidthPx = 0f, gapPx = 8f))
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 10f, trackWidthPx = 8f, gapPx = 8f))
        assertEquals(0, glassSegmentedTabIndexAt(xPx = 10f, trackWidthPx = 100f, gapPx = 8f, tabCount = 0))
    }
}

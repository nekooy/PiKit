package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerCardCornerTest {
    @Test
    fun `the card corner starts at the display's radius and ends at the page's`() {
        assertEquals(18f, lerpCardCornerPx(startPx = 18f, endPx = 80f, progress = 0f), 0f)
        assertEquals(80f, lerpCardCornerPx(startPx = 18f, endPx = 80f, progress = 1f), 0f)
        assertEquals(49f, lerpCardCornerPx(startPx = 18f, endPx = 80f, progress = 0.5f), 0f)
    }

    @Test
    fun `progress outside the drag is clamped`() {
        assertEquals(18f, lerpCardCornerPx(startPx = 18f, endPx = 80f, progress = -0.4f), 0f)
        assertEquals(80f, lerpCardCornerPx(startPx = 18f, endPx = 80f, progress = 1.4f), 0f)
    }
}

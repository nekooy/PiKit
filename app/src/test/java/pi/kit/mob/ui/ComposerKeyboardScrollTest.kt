package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pixel fixtures for the measure policy used by ChatViewport, not a second inset calculator. */
class ComposerKeyboardScrollTest {
    private fun window(
        ime: Int,
        height: Int = 1280,
        bars: Int = 96,
        ownsIme: Boolean = true,
    ) = ChatViewportEdges(
        height = height,
        header = 220,
        ime = ime,
        bars = bars,
        air = 24,
        liftByIme = ownsIme,
    )

    private fun ChatViewportEdges.frame(band: Int = 278) =
        place(composerHeight = band, tailSpace = 52, hasCards = true)

    @Test
    fun `the measured band and transcript tail edge move together through an interrupted close`() {
        // 720 × 1280, 2x density: the composer is 278 px tall and its foot
        // changes from 120 to 646. Revisit a height from both directions.
        val trace = listOf(
            0 to 882, 50 to 882, 96 to 882, 180 to 798, 622 to 356,
            557 to 421, 322 to 656, 194 to 784, 322 to 656, 622 to 356,
            619 to 359, 345 to 633, 101 to 877, 92 to 882, 0 to 882,
        )
        for ((ime, expectedTop) in trace) {
            val p = window(ime).frame()
            assertEquals(expectedTop, p.composerTop)
            assertEquals(330, p.tailPadding)
            assertEquals(expectedTop - 52, p.transcriptHeight - p.tailPadding)
        }
    }

    @Test
    fun `the first wrap and a second wrap each move the tail by 38 pixels immediately`() {
        val open = window(622)
        assertEquals(ChatPlacement(356, 634, 330), open.frame())
        assertEquals(ChatPlacement(318, 634, 368), open.frame(316))
        assertEquals(ChatPlacement(280, 634, 406), open.frame(354))
        // A draft can shrink in the same pass as the IME, e.g. on send.
        assertEquals(ChatPlacement(578, 856, 330), window(400).frame())
        assertEquals(ChatPlacement(882, 1160, 330), window(0).frame())
    }

    @Test
    fun `the first message gets a scrollable viewport without lifting the empty or loading page`() {
        val open = window(622)
        assertEquals(1280, open.place(278, tailSpace = 52, hasCards = false).transcriptHeight)
        assertEquals(634, open.frame().transcriptHeight)
        assertEquals(304, open.frame().transcriptHeight - open.frame().tailPadding)
    }

    @Test
    fun `switching navigation modes under an open keyboard does not move the visible edge`() {
        val open = ChatPlacement(356, 634, 330)
        for (bars in listOf(96, 48, 0)) assertEquals(open, window(622, bars = bars).frame())
        assertEquals(ChatPlacement(978, 1256, 330), window(0, bars = 0).frame())
    }

    @Test
    fun `the history search keyboard does not lift any part of the page behind it`() {
        for (ime in listOf(0, 97, 622, 400, 0)) {
            val edges = window(ime, ownsIme = false)
            assertEquals(940, edges.maxComposerHeight)
            assertEquals(ChatPlacement(882, 1160, 330), edges.frame())
        }
    }

    @Test
    fun `a tall editor stops at the header and releases its cap during close`() {
        val open = window(622)
        assertEquals(414, open.maxComposerHeight)
        assertEquals(ChatPlacement(220, 634, 466), open.frame(open.maxComposerHeight))
        val closing = window(492)
        assertEquals(544, closing.maxComposerHeight)
        assertEquals(ChatPlacement(258, 764, 558), closing.frame(506))
        assertEquals(ChatPlacement(654, 1160, 558), window(0).frame(506))
    }

    @Test
    fun `a resize already excluding the IME does not pay for the keyboard twice`() {
        val resized = window(0, height = 658, bars = 0)
        assertEquals(634, resized.composerBottom)
        assertEquals(ChatPlacement(356, 634, 330), resized.frame())
        val tiny = window(622, height = 480)
        assertEquals(0, tiny.maxComposerHeight)
        assertEquals(480, tiny.foot)
        assertEquals(ChatPlacement(0, 0, 52), tiny.frame(0))
    }
}

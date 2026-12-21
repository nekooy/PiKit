package pi.kit.mob.ui.chat

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptLayoutTest {
    private data class Row(val key: Int, val height: Int, val answer: AnswerOrigin? = null)

    // The last slot is the waiting/compaction status, empty in most frames.
    private fun layout(
        cards: List<Row>,
        anchor: ReadingAnchor? = null,
        scroll: Int = 0,
        edge: Int = 830,
        status: Int = 0,
        height: Int = edge + 330,
        onMeasure: (Int) -> Unit = {},
    ): TranscriptFrame<Row> {
        val visited = mutableSetOf<Int>()
        return measureTranscript(
            count = cards.size + 1,
            height = height,
            header = 240,
            edge = edge,
            anchor = anchor,
            scroll = scroll,
            key = { cards.getOrNull(it)?.key ?: -1 },
            indexOf = { key -> cards.indexOfFirst { it.key == key } },
            measure = { index ->
                assertTrue("double measurement of $index", visited.add(index))
                onMeasure(index)
                cards.getOrNull(index) ?: Row(-1, status)
            },
            size = { it.height },
            answerOrigin = { _, row -> row.answer },
        )
    }

    private fun TranscriptFrame<Row>.top(key: Int): Int {
        val index = rows.indexOfFirst { it.key == key }
        check(index >= 0) { "missing $key in $rows" }
        return firstTop + rows.take(index).sumOf { it.height }
    }

    @Test
    fun `only the tail follows the keyboard, even one pixel away is a reading position`() {
        val cards = List(50) { Row(it, 275) }
        val edges = listOf(830, 689, 304, 266, 168, 490, 305, 830)
        for (away in listOf(1, 553, 6500, 13160)) {
            val initial = layout(cards, scroll = -away)
            val key = initial.metrics.anchor.index
            var anchor = initial.metrics.anchor
            for (edge in edges) {
                val reading = layout(cards, anchor, edge = edge)
                assertEquals(initial.top(key), reading.top(key))
                assertEquals((edge - 240).coerceAtLeast(0), reading.metrics.viewport)
                assertTrue(reading.metrics.newer)
                assertEquals(0, reading.consumed)
                anchor = reading.metrics.anchor
                val following = layout(cards, edge = edge)
                assertEquals(edge - 275, following.top(49))
                assertFalse(following.metrics.newer)
            }
        }
    }

    @Test
    fun `closing after scrolling with the IME open only fills the exposed gap at the end`() {
        val cards = List(10) { Row(it, 275) }
        val reading = layout(cards, edge = 304, scroll = -170)
        assertEquals(199, reading.top(9))
        val beforeLimit = layout(cards, reading.metrics.anchor, edge = 473)
        assertEquals(199, beforeLimit.top(9))
        assertTrue(beforeLimit.metrics.newer)
        val closed = layout(cards, beforeLimit.metrics.anchor, edge = 830)
        assertEquals(555, closed.top(9))
        assertEquals(0, closed.consumed)
        assertFalse(closed.metrics.newer)
    }

    @Test
    fun `a drag while dismissing the keyboard moves history only by the drag`() {
        val cards = List(50) { Row(it, 275) }
        val initial = layout(cards, scroll = -4500)
        val key = initial.metrics.anchor.index
        val open = layout(cards, initial.metrics.anchor, edge = 304)
        val closing = layout(cards, open.metrics.anchor, scroll = -38, edge = 490)
        assertEquals(-38, closing.consumed)
        assertEquals(initial.top(key) + 38, closing.top(key))
        val closed = layout(cards, closing.metrics.anchor)
        assertEquals(closing.top(key), closed.top(key))
    }

    @Test
    fun `a growing reply keeps already read lines stationary even while the keyboard reverses`() {
        val prompt = Row(1, 265)
        val cards = listOf(prompt, Row(2, 1300))
        val reading = layout(cards, scroll = -211)
        assertEquals(-259, reading.top(2))
        assertTrue(reading.metrics.newer)
        var anchor = reading.metrics.anchor
        for ((growth, ime) in listOf(54 to 0, 108 to 211, 180 to 526, 230 to 194, 290 to 351, 352 to 0)) {
            val next = layout(listOf(prompt, Row(2, 1300 + growth)), anchor, edge = 830 - ime)
            assertEquals(-259, next.top(2))
            assertEquals(211 + growth + ime, next.metrics.distanceToTail)
            assertEquals(0, next.consumed)
            anchor = next.metrics.anchor
        }
    }

    @Test
    fun `settling inserts a 75 pixel summary above the same text without pushing it down`() {
        val live = Row(1, 1360, AnswerOrigin("reply", 64))
        val reading = layout(listOf(live), scroll = -562)
        assertEquals(96, reading.top(1) + 64)
        val settled = Row(1, 1960, AnswerOrigin("reply", 139))
        val open = layout(listOf(settled), reading.metrics.anchor, edge = 304)
        assertEquals(582, open.top(1) + 139 + 9 * 54)
        val closed = layout(listOf(settled), open.metrics.anchor)
        assertEquals(582, closed.top(1) + 139 + 9 * 54)
        // A new response in this turn is a different subject, not a relocated line.
        val replacement = Row(1, 2250, AnswerOrigin("next", 1340))
        assertEquals(closed.top(1), layout(listOf(replacement), closed.metrics.anchor).top(1))
    }

    @Test
    fun `a short conversation grows down from the header until the next pixel overflows`() {
        val prompt = Row(1, 210)
        for (h in listOf(0, 12, 160, 379, 380, 381, 780, 380, 42)) {
            val frame = layout(listOf(prompt, Row(2, h)))
            val overflow = (h - 380).coerceAtLeast(0)
            assertEquals(240 - overflow, frame.top(1))
            assertEquals(450 - overflow, frame.top(2))
            assertEquals(overflow > 0, frame.metrics.older)
            assertFalse(frame.metrics.newer)
            assertEquals(0, frame.metrics.distanceToTail)
        }
    }

    @Test
    fun `the keyboard takes up free space before lifting a short turn and releases it on reversal`() {
        val cards = listOf(Row(1, 266), Row(2, 247))
        // The closed viewport has 77 spare pixels. At 753 the last row just fits.
        val trace = listOf(
            830 to 240, 754 to 240, 753 to 240, 752 to 239, 304 to -209,
            700 to 187, 780 to 240, 746 to 233, 830 to 240,
        )
        for ((edge, y) in trace) {
            val frame = layout(cards, edge = edge)
            assertEquals(y, frame.top(1))
            assertEquals(y + 266, frame.top(2))
            assertFalse(frame.metrics.newer)
            assertEquals(0, frame.metrics.distanceToTail)
            assertEquals(0, frame.consumed)
        }
    }

    @Test
    fun `a collapsed or restored short history has no scroll range or phantom drag consumption`() {
        val cards = listOf(Row(1, 140), Row(2, 80), Row(3, 126), Row(4, 72))
        val tall = layout(cards.dropLast(1) + Row(4, 1200), scroll = -225)
        for (anchor in listOf(null, tall.metrics.anchor, ReadingAnchor(3, 4, 0))) {
            for (scroll in listOf(0, -45, 72, -2000, 2000)) {
                val frame = layout(cards, anchor, scroll)
                assertEquals(240, frame.top(1))
                assertEquals(586, frame.top(4))
                assertEquals(0, frame.consumed)
                assertFalse(frame.metrics.older || frame.metrics.newer)
                assertEquals(0, frame.metrics.distanceToTail)
                assertEquals(ReadingAnchor(0, 1, 0), frame.metrics.anchor)
            }
        }
    }

    @Test
    fun `waiting, first token, wrapping and a late formula only displace overflowing content`() {
        val prompt = Row(1, 210)
        val waiting = layout(listOf(prompt), status = 50)
        assertEquals(240, waiting.top(1))
        assertEquals(450, waiting.top(-1))
        assertFalse(waiting.metrics.older)
        assertEquals(239, layout(listOf(prompt), status = 50, edge = 499).top(1))
        for (h in listOf(12, 160, 780, 2391, 1840)) {
            for (edge in listOf(830, 304, 266, 228, 304, 830)) {
                val frame = layout(listOf(prompt, Row(2, h)), edge = edge)
                assertEquals(minOf(450, edge - h), frame.top(2))
                assertFalse(frame.metrics.newer)
                assertEquals(edge - 240 < 210 + h, frame.metrics.older)
            }
        }
    }

    @Test
    fun `disclosure grows below its control and a collapse cannot leave an empty tail`() {
        val cards = listOf(Row(1, 780), Row(2, 340))
        val atEnd = layout(cards)
        val expanded = layout(listOf(cards.first(), Row(2, 1190)), atEnd.metrics.anchor)
        assertEquals(490, expanded.top(2))
        assertEquals(850, expanded.metrics.distanceToTail)
        val below = layout(listOf(cards.first(), Row(2, 1190)), expanded.metrics.anchor, scroll = 800)
        val collapsed = layout(cards, below.metrics.anchor)
        assertEquals(490, collapsed.top(2))
        assertFalse(collapsed.metrics.newer)
        assertEquals(0, collapsed.consumed)
    }

    @Test
    fun `a keyed history anchor survives prepend, new turn, and a change of input height`() {
        val cards = List(32) { Row(it, 265) }
        val before = layout(cards, scroll = -1100)
        val saved = before.metrics.anchor
        val changed = listOf(Row(88, 730)) + cards + Row(90, 500)
        val after = layout(changed, saved, edge = 792)
        assertEquals(before.top(27), after.top(27))
        assertEquals(saved.index + 1, after.metrics.anchor.index)
        val restored = layout(changed, after.metrics.anchor)
        assertEquals(before.top(27), restored.top(27))
    }

    @Test
    fun `first prompt and final timestamp are reachable and excess drag is returned`() {
        val short = listOf(Row(1, 266), Row(2, 247))
        val top = layout(short, scroll = -2000, edge = 304)
        assertEquals(240, top.top(1))
        assertEquals(-449, top.consumed)
        assertFalse(top.metrics.older)
        val bottom = layout(short, top.metrics.anchor, scroll = 2000, edge = 304)
        assertEquals(449, bottom.consumed)
        assertEquals(57, bottom.top(2))
        val closed = layout(short, top.metrics.anchor)
        assertEquals(240, closed.top(1))
        assertEquals(0, closed.consumed)
        assertFalse(closed.metrics.older || closed.metrics.newer)
    }

    @Test
    fun `restoring a distant position does not walk the whole history`() {
        val cards = List(10000) { Row(it, 280) }
        val visited = mutableListOf<Int>()
        val end = layout(cards, onMeasure = { visited.add(it) })
        assertEquals(550, end.top(9999))
        assertEquals(listOf(10000, 9999, 9998, 9997), visited)
        visited.clear()
        val middle = layout(cards, ReadingAnchor(514, 514, -111), onMeasure = { visited.add(it) })
        assertEquals(129, middle.top(514))
        assertTrue(visited.all { it in 513..517 })
    }

    @Test
    fun `a drag interrupting a glide picks up the rendered position without restarting at the end`() {
        val cards = List(50) { Row(it, 275) }
        for (remaining in listOf(1180, 514, 193, 62, 1, 0)) {
            val glide = layout(cards, scroll = -remaining)
            assertEquals(remaining, glide.metrics.distanceToTail)
            val key = glide.metrics.anchor.index
            val interrupted = layout(cards, glide.metrics.anchor, scroll = -19)
            assertEquals(glide.top(key) + 19, interrupted.top(key))
            assertTrue(interrupted.metrics.newer)
        }
    }

    @Test
    fun `variable height lazy layout agrees with a full column across both scroll limits`() {
        val random = Random(451)
        val cards = List(63) { Row(it, random.nextInt(4, 1024)) }
        val offsets = cards.runningFold(0) { y, row -> y + row.height }
        var offset = 0
        var anchor: ReadingAnchor? = null
        repeat(1200) {
            val edge = random.nextInt(280, 1040)
            val scroll = random.nextInt(-2300, 2300)
            val limit = offsets.last() - (edge - 240)
            val before = if (anchor == null) limit else offset.coerceAtMost(limit)
            offset = (before + scroll).coerceIn(0, limit)
            // Resize and gesture have distinct ownership, even at the top boundary.
            val resized = layout(cards, anchor, edge = edge)
            val frame = layout(cards, resized.metrics.anchor, scroll, edge)
            assertEquals(offset - before, frame.consumed)
            assertEquals(offset < limit, frame.metrics.newer)
            assertEquals(offset > 0, frame.metrics.older)
            val top = 240 - offset
            cards.forEachIndexed { index, row ->
                val y = top + offsets[index]
                if (y < edge + 330 && y + row.height > 0) assertEquals(y, frame.top(index))
            }
            anchor = frame.metrics.anchor.takeIf { frame.metrics.newer }
        }
    }
}

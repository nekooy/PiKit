package pi.kit.mob.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The keyboard's other dismissal path: the reader's own scroll of the transcript.
 *
 * A tap outside already clears the composer's focus through `detectTapGestures`, but
 * that detector cancels as soon as the finger leaves the touch slop, so a drag reached
 * the list and left the keyboard up. These cases pin the connection that sees the
 * scroll: one dismissal per drag, a programmatic scroll never, and no scroll consumed.
 */
class ScrollDismissKeyboardTest {

    private class Counter {
        var dismissals = 0

        fun connection() = ScrollDismissKeyboardConnection { dismissals++ }
    }

    @Test
    fun `the first user scroll delta of a drag dismisses once`() {
        val counter = Counter()
        val connection = counter.connection()
        assertEquals(Offset.Zero, connection.onPreScroll(Offset(0f, -12f), NestedScrollSource.UserInput))
        assertEquals(1, counter.dismissals)
        connection.onPreScroll(Offset(0f, -18f), NestedScrollSource.UserInput)
        connection.onPreScroll(Offset(0f, 4f), NestedScrollSource.UserInput)
        assertEquals(1, counter.dismissals)
    }

    @Test
    fun `the next drag dismisses again after the fling that ends the first`() {
        val counter = Counter()
        val connection = counter.connection()
        connection.onPreScroll(Offset(0f, -12f), NestedScrollSource.UserInput)
        runBlocking { connection.onPreFling(Velocity.Zero) }
        connection.onPreScroll(Offset(0f, -12f), NestedScrollSource.UserInput)
        assertEquals(2, counter.dismissals)
    }

    @Test
    fun `a programmatic scroll does not dismiss`() {
        val counter = Counter()
        val connection = counter.connection()
        connection.onPreScroll(Offset(0f, -12f), NestedScrollSource.SideEffect)
        assertEquals(0, counter.dismissals)
        connection.onPreScroll(Offset(0f, -12f), NestedScrollSource.UserInput)
        assertEquals(1, counter.dismissals)
    }

    @Test
    fun `the connection never consumes the scroll`() {
        val counter = Counter()
        val connection = counter.connection()
        val available = Offset(0f, -14f)
        assertEquals(Offset.Zero, connection.onPreScroll(available, NestedScrollSource.UserInput))
    }
}

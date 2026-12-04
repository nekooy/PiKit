package pi.kit.mob.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pi.kit.mob.pi.ReplyStatus

/**
 * The personalization switch's two moments, pinned without a provider stream.
 *
 * A real stream is the only way to see the block move, but the decision itself is one
 * line and it is the part that can be wrong: only the current step opens, only while its
 * thinking is arriving, and the same call closes it once that thinking is over — which is
 * not the same moment as the step ending.
 */
class ThinkingAutoExpandTest {

    @Test
    fun `a streaming step whose thinking is arriving opens when the switch is on`() {
        assertTrue(
            shouldExpandThinking(true, ReplyStatus.Streaming, hasThinking = true, thinkingDone = false),
        )
    }

    @Test
    fun `thinking that has ended folds while the step is still streaming`() {
        assertFalse(
            shouldExpandThinking(true, ReplyStatus.Streaming, hasThinking = true, thinkingDone = true),
        )
    }

    @Test
    fun `a finished step folds`() {
        assertFalse(shouldExpandThinking(true, ReplyStatus.Done, hasThinking = true, thinkingDone = true))
        assertFalse(shouldExpandThinking(true, ReplyStatus.Stopped, hasThinking = true, thinkingDone = true))
        assertFalse(shouldExpandThinking(true, ReplyStatus.Error, hasThinking = true, thinkingDone = true))
    }

    @Test
    fun `no thinking yet leaves the block closed`() {
        assertFalse(
            shouldExpandThinking(true, ReplyStatus.Streaming, hasThinking = false, thinkingDone = false),
        )
    }

    @Test
    fun `the switch off never opens by itself`() {
        assertFalse(
            shouldExpandThinking(false, ReplyStatus.Streaming, hasThinking = true, thinkingDone = false),
        )
    }
}

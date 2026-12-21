package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Test

/**
 * The draft's life across a new conversation.
 *
 * A new conversation from the bar's add mark, `/new` or the drawer's mode switch is
 * created because the reader had already typed the message into the conversation they
 * are leaving. The words and the attachments move to the new conversation's composer
 * with it, and the old conversation does not keep a copy; the transcript's scroll
 * state is not part of a draft and is not carried.
 */
class ComposerDraftTest {

    @Test
    fun `a newborn conversation takes over the draft of the one it replaces`() {
        val old = ChatComposerState()
        old.input = "帮我检查一下这个报错"
        old.notice = "图片已超过上限"
        val fresh = ChatComposerState()

        fresh.takeDraftFrom(old)

        assertEquals("帮我检查一下这个报错", fresh.input)
        assertEquals("图片已超过上限", fresh.notice)
        assertEquals("", old.input)
        assertEquals(null, old.notice)
    }

    @Test
    fun `the transcript state does not travel with the draft`() {
        val old = ChatComposerState()
        old.input = "下一句"
        val fresh = ChatComposerState()

        fresh.takeDraftFrom(old)

        assertNotSame(old.listState, fresh.listState)
        assertEquals(false, fresh.transcriptPlaced.value)
        assertEquals(false, old.transcriptPlaced.value)
        assertNotNull(fresh.listState)
    }

    @Test
    fun `an empty draft is taken over too and the new conversation stays empty`() {
        val old = ChatComposerState()
        val fresh = ChatComposerState()

        fresh.takeDraftFrom(old)

        assertEquals("", fresh.input)
    }
}

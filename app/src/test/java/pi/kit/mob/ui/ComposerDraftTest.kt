package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Where a draft lives when the conversation changes.
 *
 * A conversation with messages owns its draft: it is still there when the reader comes
 * back to it, and starting another conversation does not take it along. A conversation
 * with no messages yet is every other new conversation — they all share one draft, so
 * the bar's add mark, `/new` and the drawer's mode switch leave the reader looking at
 * the sentence they had typed. The first message makes that shared draft the
 * conversation's own.
 */
class ComposerDraftTest {

    @Test
    fun `message-less conversations share one draft`() {
        val states = ChatComposerStates<String>()
        val first = states.forConversation("first", hasNoMessages = true)
        val second = states.forConversation("second", hasNoMessages = true)

        first.input = "帮我检查一下这个报错"
        first.notice = "图片已超过上限"

        assertEquals("帮我检查一下这个报错", second.input)
        assertEquals("图片已超过上限", second.notice)
        // The transcript state is not part of a draft and is never shared.
        assertNotSame(first.listState, second.listState)
    }

    @Test
    fun `a conversation with messages keeps its own draft when another is opened`() {
        val states = ChatComposerStates<String>()
        val old = states.forConversation("old", hasNoMessages = false)
        old.input = "还没发出去的一句"

        val fresh = states.forConversation("fresh", hasNoMessages = true)

        assertEquals("还没发出去的一句", old.input)
        assertEquals("", fresh.input)
    }

    @Test
    fun `the first message turns the shared draft into that conversation's own`() {
        val states = ChatComposerStates<String>()
        val shared = states.forConversation("a", hasNoMessages = true)
        shared.input = "下一句"

        val adopted = states.forConversation("a", hasNoMessages = false)

        assertSame(shared, adopted)
        assertEquals("下一句", adopted.input)

        val next = states.forConversation("next", hasNoMessages = true)
        assertEquals("", next.input)
    }

    @Test
    fun `a saved conversation being read is not a message-less new conversation`() {
        val states = ChatComposerStates<String>()
        val new = states.forConversation("new", hasNoMessages = true)
        new.input = "新对话的草稿"

        val loading = states.forConversation("history", hasNoMessages = false)

        assertEquals("", loading.input)
    }

    @Test
    fun `a conversation with messages is stable across returns`() {
        val states = ChatComposerStates<String>()
        val owned = states.forConversation("a", hasNoMessages = false)
        states.forConversation("b", hasNoMessages = false).input = "b 的草稿"
        owned.input = "a 的草稿"

        val again = states.forConversation("a", hasNoMessages = false)

        assertSame(owned, again)
        assertEquals("a 的草稿", again.input)
    }
}

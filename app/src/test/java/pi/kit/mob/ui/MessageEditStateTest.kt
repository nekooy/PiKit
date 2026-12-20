package pi.kit.mob.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pi.kit.mob.pi.ChatItem
import pi.kit.mob.pi.ChatTurn
import pi.kit.mob.pi.ConversationState
import pi.kit.mob.pi.ReplyStatus
import pi.kit.mob.pi.ToolState

/**
 * The pure state behind editing a prompt: which cards are invalidated below it, and
 * when the "waiting for a first reply" dots belong on screen.
 */
class MessageEditStateTest {

    private fun prompt(key: String) =
        TranscriptCard.Prompt(TranscriptRow.Message(ChatItem.User(key = key, text = "question")))

    private fun answer(turn: Int) = TranscriptCard.Answer(
        rows = listOf(TranscriptRow.Message(ChatItem.Assistant(key = "a-$turn", text = "answer"))),
        turn = turn,
    )

    @Test
    fun `the prompt being edited and every card above it stay live`() {
        val cards = listOf(prompt("p0"), answer(0), prompt("p1"), answer(1))

        val invalidatedFrom = firstInvalidatedCardIndex(cards, "p1")
        assertEquals(3, invalidatedFrom)
        assertFalse("the prompt itself is not invalidated", 2 >= invalidatedFrom)
    }

    @Test
    fun `everything after the edited prompt is invalidated`() {
        val cards = listOf(prompt("p0"), answer(0), prompt("p1"), answer(1), answer(2))
        val from = firstInvalidatedCardIndex(cards, "p0")

        assertEquals(1, from)
        assertEquals(listOf(1, 2, 3, 4), (from until cards.size).toList())
    }

    @Test
    fun `editing a nonexistent prompt does not invalidate unrelated cards`() {
        val cards = listOf(prompt("p0"), answer(0))
        assertEquals(-1, firstInvalidatedCardIndex(cards, "gone"))
        assertEquals(-1, firstInvalidatedCardIndex(cards, null))
    }

    @Test
    fun `editing the last prompt leaves every card at full contrast`() {
        val cards = listOf(prompt("p0"), answer(0), prompt("p1"))
        val from = firstInvalidatedCardIndex(cards, "p1")
        assertTrue((from..<cards.size).isEmpty())
    }

    private fun state(
        items: List<ChatItem>,
        streaming: Boolean = true,
    ) = ConversationState(items = items, isStreaming = streaming)

    @Test
    fun `a sent prompt with an empty streaming assistant is waiting for its first reply`() {
        val shown = state(
            listOf(
                ChatItem.User(key = "p", text = "hello"),
                ChatItem.Assistant(key = "a", status = ReplyStatus.Streaming),
            ),
        )
        assertTrue(shown.awaitingFirstReply())
        assertFalse(shown.copy(isStreaming = false).awaitingFirstReply())
    }

    @Test
    fun `a prompt alone is waiting, but an idle conversation is not`() {
        assertTrue(state(listOf(ChatItem.User(key = "p", text = "hello"))).awaitingFirstReply())
        assertFalse(state(emptyList(), streaming = true).awaitingFirstReply())
        assertFalse(state(listOf(ChatItem.User(key = "p", text = "hello")), streaming = false).awaitingFirstReply())
    }

    @Test
    fun `the first visible assistant activity ends the waiting state`() {
        val prompt = ChatItem.User(key = "p", text = "hello")
        assertFalse(state(listOf(prompt, ChatItem.Assistant(key = "a", thinking = "thinking", status = ReplyStatus.Streaming))).awaitingFirstReply())
        assertFalse(state(listOf(prompt, ChatItem.Assistant(key = "a", text = "hi", status = ReplyStatus.Streaming))).awaitingFirstReply())
        assertFalse(state(listOf(prompt, ChatItem.Assistant(key = "a", error = "boom", status = ReplyStatus.Error))).awaitingFirstReply())
        assertFalse(state(listOf(prompt, ChatItem.Assistant(key = "a", status = ReplyStatus.Stopped))).awaitingFirstReply())
        assertFalse(state(listOf(prompt, ChatItem.Tool(key = "t", name = "bash", state = ToolState.Running))).awaitingFirstReply())
    }

    @Test
    fun `a notice or older answer before the newest prompt does not suppress the dots`() {
        val shown = state(
            listOf(
                ChatItem.User(key = "old", text = "old"),
                ChatItem.Assistant(key = "old-a", text = "old answer"),
                ChatItem.User(key = "new", text = "new"),
                ChatItem.Notice(key = "n", text = "retrying"),
                ChatItem.Assistant(key = "new-a", status = ReplyStatus.Streaming),
            ),
        )
        assertTrue(shown.awaitingFirstReply())
    }

    @Test
    fun `keepFolded retains the hidden row for the animated fold without changing the default read`() {
        val state = ConversationState(
            items = listOf(
                ChatItem.User(key = "p", text = "question"),
                ChatItem.Tool(key = "t", name = "bash", state = ToolState.Succeeded),
                ChatItem.Assistant(key = "a", text = "answer", status = ReplyStatus.Done),
            ),
            turns = listOf(ChatTurn(promptKey = "p", finalReplyKey = "a", startedAt = 1, finishedAt = 2)),
        )

        val regular = transcriptRows(state, expanded = emptySet())
        assertTrue(regular.none { it is TranscriptRow.Message && it.item is ChatItem.Tool })
        assertFalse(regular.filterIsInstance<TranscriptRow.Message>().any { it.foldedByTurn })

        val kept = transcriptRows(state, expanded = emptySet(), keepFolded = true)
        val hidden = kept.single { it is TranscriptRow.Message && it.item is ChatItem.Tool } as TranscriptRow.Message
        assertTrue(hidden.foldedByTurn)
        assertEquals(3, kept.count { it is TranscriptRow.Message })
    }
}

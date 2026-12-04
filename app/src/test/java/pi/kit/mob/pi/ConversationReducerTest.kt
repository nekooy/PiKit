package pi.kit.mob.pi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Drives the reducer with the event ordering observed from a live pi 0.85.1
 * process, so the transcript shown to the user is pinned to real wire behaviour.
 */
class ConversationReducerTest {

    private fun fold(vararg lines: String): ConversationState =
        ConversationReducer.reduceAll(ConversationState(), lines.map(PiRecordParser::parse))

    private fun ConversationState.assistants() = items.filterIsInstance<ChatItem.Assistant>()
    private fun ConversationState.users() = items.filterIsInstance<ChatItem.User>()
    private fun ConversationState.tools() = items.filterIsInstance<ChatItem.Tool>()

    @Test
    fun `folds a complete turn into a user and an assistant message`() {
        val state = fold(
            """{"id":"1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"claude-sonnet-4-5","name":"Claude Sonnet 4.5","api":"anthropic-messages","provider":"anthropic","contextWindow":1000000,"input":["text","image"]},"thinkingLevel":"medium","isStreaming":false,"sessionId":"01a08e58"}}""",
            """{"id":"2","type":"response","command":"prompt","success":true}""",
            """{"type":"agent_start"}""",
            """{"type":"turn_start"}""",
            """{"type":"message_start","message":{"role":"user","content":[{"type":"text","text":"say hi"}],"timestamp":1789094592681}}""",
            """{"type":"message_end","message":{"role":"user","content":[{"type":"text","text":"say hi"}],"timestamp":1789094592681}}""",
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","usage":{"input":10,"output":1,"totalTokens":11,"cost":{"total":0.001}},"assistantMessageEvent":{"type":"text_start","contentIndex":0}}""",
            """{"type":"message_update","usage":{"input":10,"output":2,"totalTokens":12,"cost":{"total":0.002}},"assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":"Hello"}}""",
            """{"type":"message_update","usage":{"input":10,"output":3,"totalTokens":13,"cost":{"total":0.003}},"assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":", world"}}""",
            """{"type":"message_update","usage":{"input":10,"output":3,"totalTokens":13,"cost":{"total":0.003}},"assistantMessageEvent":{"type":"text_end","contentIndex":0,"content":"Hello, world"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[{"type":"text","text":"Hello, world"}],"stopReason":"stop","usage":{"input":10,"output":3,"totalTokens":13,"cost":{"total":0.003}}}}""",
            """{"type":"turn_end","message":{},"toolResults":[]}""",
            """{"type":"agent_end","messages":[],"willRetry":false}""",
            """{"type":"agent_settled"}""",
        )

        assertEquals(1, state.users().size)
        assertEquals("say hi", state.users().first().text)

        assertEquals(1, state.assistants().size)
        assertEquals("Hello, world", state.assistants().first().text)
        assertFalse(state.assistants().first().isStreaming)
        assertNull(state.assistants().first().error)

        assertFalse(state.isStreaming)
        assertEquals("claude-sonnet-4-5", state.model?.id)
        assertEquals("anthropic", state.model?.provider)
        assertTrue(state.model!!.isUsable)
        assertTrue(state.model!!.supportsImages)
        assertEquals("01a08e58", state.sessionId)
        // `usage` now separates the live message's running total from the session
        // total, because pi's per-message reports are cumulative and adding each
        // one counted the same tokens repeatedly. `usage.total` is what the UI
        // shows: the finalized messages plus the live one.
        assertEquals(13L, state.usage.total.total)
        assertEquals("the message streamed and then ended, so it is counted once", 13L, state.usage.session.total)
        assertEquals(UsageInfo.EMPTY, state.usage.message)
    }

    /**
     * Captured verbatim from the device, where the UI showed `deepseek/` with an
     * empty model id even though pi returned one. Pinning the real payload here
     * is what localises that class of bug.
     */
    @Test
    fun `reads provider and model id from a real get_state payload`() {
        val state = fold(
            """{"id":"1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-flash","name":"deepseek-flash","api":"openai-completions","baseUrl":"https://api.deepseek.com","provider":"deepseek","reasoning":true,"input":["text"],"cost":{"input":0.435,"output":0.87,"cacheRead":0.003625,"cacheWrite":0},"contextWindow":1000000,"maxTokens":384000,"compat":{"supportsStore":false},"thinkingLevelMap":{"high":"high"}},"thinkingLevel":"high","isStreaming":false,"isCompacting":false,"steeringMode":"one-at-a-time","followUpMode":"one-at-a-time","sessionFile":"/data/user/0/pi.kit.mob/files/pi-sessions/x.jsonl","sessionId":"01a08ef0","autoCompactionEnabled":true,"messageCount":0,"pendingMessageCount":0}}""",
        )
        assertEquals("deepseek", state.model?.provider)
        assertEquals("deepseek-flash", state.model?.id)
        assertTrue(state.model!!.isUsable)
    }

    @Test
    fun `reads provider and model id from a real get_state response`() {
        val state = fold(
            """{"id":"s1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"claude-sonnet-4-5","name":"Claude Sonnet 4.5","api":"anthropic-messages","provider":"anthropic","contextWindow":1000000,"input":["text","image"]},"thinkingLevel":"medium","sessionId":"x"}}""",
        )
        assertEquals("claude-sonnet-4-5", state.model?.id)
        assertEquals("anthropic", state.model?.provider)
    }

    /**
     * A stub model is reported when nothing is authenticated. Presence does not
     * mean usability, and the UI relies on this distinction.
     */
    @Test
    fun `detects the unauthenticated placeholder model`() {
        val state = fold(
            """{"id":"s1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"unknown","name":"unknown","api":"unknown","provider":"unknown","baseUrl":"","contextWindow":0,"input":[]},"thinkingLevel":"off","sessionId":"x"}}""",
        )
        assertNotNull(state.model)
        assertFalse(state.model!!.isUsable)
    }

    /**
     * The capability the image switch exists for, read the way pi reports it.
     *
     * A hand-typed model id that pi's catalog does not contain is resolved from a
     * *copy* of the provider's default model (`buildFallbackModel`), so the
     * `get_state` that comes back carries that model's `input` — `["text"]` for
     * DeepSeek — and an attached image is dropped before the request is built. The
     * switch's whole purpose is to turn this false into a true, so the two readings
     * are pinned here rather than left to a screenshot.
     */
    @Test
    fun `reads the image capability from the model pi reports`() {
        val textOnly = fold(
            """{"id":"s1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-handtyped","name":"deepseek-handtyped","api":"openai-completions","provider":"deepseek","contextWindow":128000,"input":["text"]},"thinkingLevel":"medium","sessionId":"x"}}""",
        )
        val vision = fold(
            """{"id":"s1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-handtyped","name":"deepseek-handtyped","api":"openai-completions","provider":"deepseek","contextWindow":128000,"input":["text","image"]},"thinkingLevel":"medium","sessionId":"x"}}""",
        )

        assertFalse("what pi reports for a model its catalog does not know", textOnly.model!!.supportsImages)
        assertTrue("what it reports once models.json declares the model", vision.model!!.supportsImages)
    }

    @Test
    fun `a model with no input list at all does not claim image support`() {
        val state = fold(
            """{"id":"s1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"m","name":"m","provider":"deepseek","contextWindow":1000},"sessionId":"x"}}""",
        )
        assertFalse(state.model!!.supportsImages)
    }

    /**
     * The reply the thinking picker is built from.
     *
     * pi answers `get_available_thinking_levels` with the *model's* levels, derived
     * from its `thinkingLevelMap`, and the UI offers exactly those: a model with
     * four of pi's seven clamps a request it cannot honour to the next one above, so
     * a list of seven would be a menu whose rows do not do what they say. Captured
     * shape, from `deepseek-v4-pro`'s map `{minimal: null, low: null, medium: null,
     * high: "high", max: "max"}`.
     */
    @Test
    fun `reads the model's own thinking levels`() {
        val state = fold(
            """{"id":"1","type":"response","command":"get_available_thinking_levels","success":true,"data":{"levels":["off","high","max"]}}""",
        )
        assertEquals(listOf("off", "high", "max"), state.availableThinkingLevels)
    }

    @Test
    fun `an empty level list leaves the seven pi knows in place`() {
        // Not a state to publish: the picker would tick nothing, and the seven are
        // still a better answer than a blank menu.
        val state = fold(
            """{"id":"1","type":"response","command":"get_available_thinking_levels","success":true,"data":{"levels":[]}}""",
        )
        assertTrue(state.availableThinkingLevels.isEmpty())
    }

    /**
     * The levels are recorded with the model they were answered *for*, and dropped when
     * the model moves.
     *
     * A model switch is two replies — `get_state`, then the levels — so between them a
     * keyless list is the previous model's menu. The picker offered pi's seven over a
     * model that has four in exactly that window; the fix is that the list a switch
     * invalidates stops being an answer at the moment `get_state` names a new model.
     */
    @Test
    fun `the thinking levels are keyed by the model they were answered for`() {
        val onFlash = fold(
            """{"id":"1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-flash","name":"deepseek-flash","provider":"deepseek","api":"openai-completions","contextWindow":1000000,"input":["text"]},"thinkingLevel":"high","sessionId":"x"}}""",
        )
        val withLevels = ConversationReducer.reduce(
            onFlash,
            PiRecordParser.parse(
                """{"id":"2","type":"response","command":"get_available_thinking_levels","success":true,"data":{"levels":["off","low","high","max"]}}""",
            ),
        )
        assertEquals("deepseek-flash", withLevels.availableThinkingLevelsFor)
        assertEquals(listOf("off", "low", "high", "max"), withLevels.availableThinkingLevels)

        // The first reply of a switch: a different model, and no list for it yet.
        val switched = ConversationReducer.reduce(
            withLevels,
            PiRecordParser.parse(
                """{"id":"3","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-v4-pro","name":"deepseek-v4-pro","provider":"deepseek","api":"openai-completions","contextWindow":1000000,"input":["text"]},"thinkingLevel":"high","sessionId":"x"}}""",
            ),
        )
        assertTrue("the previous model's menu is not this model's", switched.availableThinkingLevels.isEmpty())
        assertNull(switched.availableThinkingLevelsFor)
    }

    /**
     * The switch the app made is shown as made on the frame the user tapped it, and
     * pi's own report closes or overrules it.
     *
     * `set_model`'s confirming `get_state` is a round trip away — 320 ms on the
     * emulator, over a second on a busy phone — and between the tap and that reply the
     * chip kept the previous model's name and clamped against its levels. Writing the
     * request into the state is what lets the display answer immediately; `get_state`
     * naming the same model confirms it and naming anything else (a `/model` typed in
     * the composer, a restart that raced the switch) drops it.
     */
    @Test
    fun `a requested model stands until get_state confirms or overrules it`() {
        val onFlash = fold(
            """{"id":"1","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-flash","name":"deepseek-flash","provider":"deepseek","api":"openai-completions","contextWindow":1000000,"input":["text"]},"thinkingLevel":"high","sessionId":"x"}}""",
        )

        // The app's own switch, written before any reply to it exists.
        val requested = onFlash.copy(requestedModel = "deepseek-v4-pro")
        assertEquals("deepseek-v4-pro", requested.requestedModel)

        // The confirmation names the requested model: pi is running it, so the
        // request has served its purpose. It is kept rather than cleared — the state
        // it names is the model the display wants anyway, and keeping it costs one
        // redundant string — which is why the assertion is on the pair agreeing.
        val confirmed = ConversationReducer.reduce(
            requested,
            PiRecordParser.parse(
                """{"id":"2","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-v4-pro","name":"deepseek-v4-pro","provider":"deepseek","api":"openai-completions","contextWindow":1000000,"input":["text"]},"thinkingLevel":"high","sessionId":"x"}}""",
            ),
        )
        assertEquals("deepseek-v4-pro", confirmed.requestedModel)
        assertEquals("deepseek-v4-pro", confirmed.model?.id)

        // pi reports something else — its report wins and the request is dropped.
        val overruled = ConversationReducer.reduce(
            requested,
            PiRecordParser.parse(
                """{"id":"3","type":"response","command":"get_state","success":true,"data":{"model":{"id":"deepseek-flash","name":"deepseek-flash","provider":"deepseek","api":"openai-completions","contextWindow":1000000,"input":["text"]},"thinkingLevel":"high","sessionId":"x"}}""",
            ),
        )
        assertNull("an overruled request is dropped", overruled.requestedModel)
        assertEquals("deepseek-flash", overruled.model?.id)
    }

    @Test
    fun `agent_end does not mark the agent idle but agent_settled does`() {
        val afterStart = fold("""{"type":"agent_start"}""")
        assertTrue(afterStart.isStreaming)

        val afterEnd = ConversationReducer.reduce(
            afterStart,
            PiRecordParser.parse("""{"type":"agent_end","messages":[],"willRetry":true}"""),
        )
        assertTrue("agent_end can be followed by a retry, so it is not idle", afterEnd.isStreaming)

        val settled = ConversationReducer.reduce(afterEnd, PiRecordParser.parse("""{"type":"agent_settled"}"""))
        assertFalse(settled.isStreaming)
    }

    @Test
    fun `renders a tool call with its streamed arguments and result`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"toolu_01","toolName":"ls"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":"{\"path\""}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":":\".\"}"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_end","contentIndex":1,"toolCall":{"type":"toolCall","id":"toolu_01","name":"ls","arguments":{"path":"."}}}}""",
            """{"type":"tool_execution_start","toolCallId":"toolu_01","toolName":"ls","args":{"path":"."}}""",
            """{"type":"tool_execution_update","toolCallId":"toolu_01","toolName":"ls","partialResult":{"content":[{"type":"text","text":"AGENTS.md"}]}}""",
            """{"type":"tool_execution_end","toolCallId":"toolu_01","toolName":"ls","result":{"content":[{"type":"text","text":"AGENTS.md\nREADME.md\nsrc\ntest\n"}]},"isError":false}""",
        )

        assertEquals(1, state.tools().size)
        val tool = state.tools().first()
        assertEquals("ls", tool.name)
        assertEquals(ToolState.Succeeded, tool.state)
        assertTrue(tool.output.contains("README.md"))
        assertTrue(tool.argumentsJson.contains("\"path\""))
    }

    /** Partial results are cumulative, so they replace rather than append. */
    @Test
    fun `replaces tool output on each partial update`() {
        val state = fold(
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":0,"id":"t1","toolName":"bash"}}""",
            """{"type":"tool_execution_update","toolCallId":"t1","partialResult":{"content":[{"type":"text","text":"line 1"}]}}""",
            """{"type":"tool_execution_update","toolCallId":"t1","partialResult":{"content":[{"type":"text","text":"line 1\nline 2"}]}}""",
        )
        assertEquals("line 1\nline 2", state.tools().first().output)
    }

    @Test
    fun `marks a failed tool call`() {
        val state = fold(
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":0,"id":"t2","toolName":"bash"}}""",
            """{"type":"tool_execution_end","toolCallId":"t2","toolName":"bash","result":{"content":[{"type":"text","text":"command not found"}]},"isError":true}""",
        )
        assertEquals(ToolState.Failed, state.tools().first().state)
    }

    /** Post-acceptance failures arrive as an assistant message, not a response. */
    @Test
    fun `surfaces an error stop reason on the assistant message`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[],"stopReason":"error","errorMessage":"403 forbidden"}}""",
        )
        assertEquals("403 forbidden", state.assistants().first().error)
        assertNull("an in-band error is not a command failure", state.lastError)
    }

    @Test
    fun `records a rejected command as a transport level error`() {
        val state = fold(
            """{"id":"n5","type":"response","command":"set_model","success":false,"error":"Model not found: nope/nope"}""",
        )
        assertEquals("Model not found: nope/nope", state.lastError)
    }

    @Test
    fun `asks the ui only for dialogs that expect an answer`() {
        val dialog = ConversationReducer.reduce(
            ConversationState(),
            PiRecordParser.parse(
                """{"type":"extension_ui_request","id":"d1","method":"confirm","title":"Really?","message":"Confirm"}""",
            ),
        )
        assertNotNull(dialog.pendingDialog)
        assertEquals("confirm", dialog.pendingDialog!!.method)

        val notification = ConversationReducer.reduce(
            ConversationState(),
            PiRecordParser.parse(
                """{"type":"extension_ui_request","id":"n1","method":"notify","message":"hi"}""",
            ),
        )
        assertNull("fire-and-forget hints must not block the agent", notification.pendingDialog)
    }

    @Test
    fun `tracks the steering and follow up queues`() {
        val state = fold(
            """{"type":"queue_update","steering":["do this instead"],"followUp":["and then this"]}""",
        )
        assertEquals(listOf("do this instead"), state.steeringQueue)
        assertEquals(listOf("and then this"), state.followUpQueue)

        val cleared = ConversationReducer.reduce(
            state,
            PiRecordParser.parse("""{"type":"agent_settled"}"""),
        )
        assertTrue(cleared.steeringQueue.isEmpty())
        assertTrue(cleared.followUpQueue.isEmpty())
    }

    @Test
    fun `reports compaction and retry as notices`() {
        val state = fold(
            """{"type":"compaction_start","reason":"threshold"}""",
            """{"type":"compaction_end","reason":"threshold","aborted":false,"willRetry":false}""",
            """{"type":"auto_retry_start","attempt":1,"maxAttempts":3,"delayMs":1000,"errorMessage":"rate limited"}""",
            """{"type":"auto_retry_end","success":true,"attempt":1}""",
        )
        val notices = state.items.filterIsInstance<ChatItem.Notice>()
        assertEquals(3, notices.size)
        assertTrue(notices.any { it.text.contains("rate limited") })
        assertFalse(state.isCompacting)
    }

    @Test
    fun `does not put its own prefix on a compaction failure pi already named`() {
        // pi 0.87 answers a failed manual compaction with the prefix already on the
        // message, and the transcript read `Compaction failed: Compaction failed:
        // Nothing to compact (session too small)`. The "nothing to compact" case
        // draws nothing at all today (see the test below); a *named* failure that
        // is something else still needs the row.
        val named = fold(
            """{"type":"compaction_end","reason":"manual","errorMessage":"Compaction failed: session grew a second head"}""",
        ).items.filterIsInstance<ChatItem.Notice>().single()
        val bare = fold(
            """{"type":"compaction_end","reason":"manual","errorMessage":"session too small"}""",
        ).items.filterIsInstance<ChatItem.Notice>().single()

        assertEquals(
            "Compaction failed: session grew a second head",
            named.text,
        )
        // A message that does not say what failed still has to be told.
        assertEquals("Compaction failed: session too small", bare.text)
    }

    @Test
    fun `a manual compaction with nothing to compact draws nothing`() {
        // The header's compress icon is enabled on an empty conversation, and every
        // tap left a warning row nothing ever cleared — measured on an emulator:
        // three taps, three identical rows. The transcript is not the place to
        // narrate that an empty conversation has nothing to summarise.
        val state = fold(
            """{"type":"compaction_end","reason":"manual","errorMessage":"Compaction failed: Nothing to compact (session too small)"}""",
        )
        assertTrue(state.items.filterIsInstance<ChatItem.Notice>().isEmpty())
        assertFalse(state.isCompacting)
    }

    @Test
    fun `an auto-compaction that finds nothing to compact still reports`() {
        // The auto path runs without a tap behind it, so silence there would hide
        // that pi tried and gave up — the reader with a growing context needs the
        // row to know compaction is not going to save them.
        val notices = fold(
            """{"type":"compaction_end","reason":"threshold","errorMessage":"Compaction failed: Nothing to compact (session too small)"}""",
        ).items.filterIsInstance<ChatItem.Notice>()
        assertEquals(1, notices.size)
    }

    @Test
    fun `tracks the session name from the undocumented event`() {
        val state = fold("""{"type":"session_info_changed","name":"refactor auth"}""")
        assertEquals("refactor auth", state.sessionName)
    }

    @Test
    fun `ignores malformed records without disturbing state`() {
        val state = fold(
            """{"type":"agent_start"}""",
            """not json at all""",
            """{"type":"session_info_changed","name":"x"}""",
        )
        assertTrue(state.isStreaming)
        assertEquals("x", state.sessionName)
    }

    @Test
    fun `keeps thinking separate from assistant text`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_delta","contentIndex":0,"delta":"weighing options"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"text_delta","contentIndex":1,"delta":"the answer"}}""",
        )
        val assistant = state.assistants().first()
        assertEquals("the answer", assistant.text)
        assertEquals("weighing options", assistant.thinking)
    }

    /**
     * The end of the thinking is its own fact, not the step's. `openai-completions`
     * sends `thinking_end` only after the tool call's arguments are complete
     * (`real-tool-turn.jsonl`), so the transcript's auto-expanded block has to fold on
     * the first sign that the model has moved on, while the step is still streaming.
     */
    @Test
    fun `a tool call after the thinking ends it while the step is still streaming`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_start","contentIndex":0}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_delta","contentIndex":0,"delta":"weighing options"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call-1","toolName":"bash"}}""",
        )
        val assistant = state.assistants().single()
        assertEquals("weighing options", assistant.thinking)
        assertEquals(ReplyStatus.Streaming, assistant.status)
        assertTrue(assistant.thinkingDone)
    }

    @Test
    fun `the answer's first token ends the thinking`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_delta","contentIndex":0,"delta":"weighing options"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"text_start","contentIndex":1}}""",
        )
        assertTrue(state.assistants().single().thinkingDone)
    }

    @Test
    fun `thinking_end ends the thinking and a second thinking block opens it again`() {
        val started = """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}"""
        val firstBlock = fold(
            started,
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_start","contentIndex":0}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_delta","contentIndex":0,"delta":"first"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_end","contentIndex":0,"content":"first"}}""",
        )
        assertTrue(firstBlock.assistants().single().thinkingDone)

        val secondBlock = fold(
            started,
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_start","contentIndex":0}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_delta","contentIndex":0,"delta":"first"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_end","contentIndex":0,"content":"first"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_start","contentIndex":2}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"thinking_delta","contentIndex":2,"delta":"second"}}""",
        )
        val assistant = secondBlock.assistants().single()
        assertEquals("firstsecond", assistant.thinking)
        assertFalse(assistant.thinkingDone)
    }

    @Test
    fun `counts attached images without keeping their payload`() {
        val state = fold(
            // What pi echoes back after a prompt with two images: the base64 is
            // part of the message, and the transcript must not carry it.
            """{"type":"message_start","message":{"role":"user","content":[{"type":"text","text":"what is this"},{"type":"image","data":"AAAAAAAA","mimeType":"image/png"},{"type":"image","data":"BBBBBBBB","mimeType":"image/jpeg"}],"timestamp":1}}""",
        )
        val user = state.users().single()
        assertEquals("what is this", user.text)
        assertEquals(2, user.imageCount)
        // The raw payload must not have leaked into any rendered field.
        assertFalse(user.text.contains("AAAA"))
    }

    @Test
    fun `shows an image-only prompt instead of dropping it`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"user","content":[{"type":"image","data":"AAAA","mimeType":"image/png"}],"timestamp":1}}""",
        )
        val user = state.users().single()
        assertEquals("", user.text)
        assertEquals(1, user.imageCount)
    }

    @Test
    fun `names each attached image by the key its copy is cached under`() {
        // The transcript draws a picture from the app's own copy, which is stored under
        // `ChatImages.keyOf` of the base64 pi echoes. The live row has nothing but that
        // echo to derive the name from, so the record is the contract.
        val state = fold(
            """{"type":"message_start","message":{"role":"user","content":[{"type":"image","data":"AAAAAAAA","mimeType":"image/png"},{"type":"image","data":"BBBBBBBB","mimeType":"image/jpeg"}],"timestamp":1}}""",
        )
        val user = state.users().single()
        assertEquals(
            listOf(ChatImages.keyOf("AAAAAAAA"), ChatImages.keyOf("BBBBBBBB")),
            user.imageKeys,
        )
        // One name per distinct picture, in the order they were sent.
        assertNotEquals(user.imageKeys[0], user.imageKeys[1])
    }

    /**
     * The tool-call records below are the **field sets pi 0.85.1 actually sends**,
     * copied from a capture of a real turn (tools/capture-pi-rpc.mjs, audited by
     * tools/audit-capture.py).
     *
     * This is the test that was missing. The earlier fixture for the same
     * lifecycle included an `id` on `toolcall_delta`, which pi never sends — of 55
     * such records in one captured turn, **none** carried one. The reducer read
     * `delta.id` to find the card, so every streamed argument update was silently
     * dropped and the fixture agreed with the bug. Nothing failed; the arguments
     * simply appeared later than they should have.
     */
    @Test
    fun `streams tool arguments using the content index, as pi actually sends them`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_c4cf250d83d04fd1ad29048f","toolName":"bash"}}""",
            // No `id` here, exactly as on the wire.
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":"{\"command\": "}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":"\"echo pik"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":"it-capture-ok\"}"}}""",
        )

        val tool = state.tools().single()
        assertEquals("bash", tool.name)
        assertEquals("the id from toolcall_start keys the card", "call_c4cf250d83d04fd1ad29048f", tool.key)
        assertEquals(1, tool.contentIndex)
        assertEquals(
            "arguments must accumulate while the call is still being streamed",
            """{"command": "echo pikit-capture-ok"}""",
            tool.argumentsJson,
        )
    }

    @Test
    fun `a new message does not stream its arguments into the previous message's tool card`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_first","toolName":"bash"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":"first"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[],"stopReason":"toolUse"}}""",
            // The next message reuses content index 1 for a different call.
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_second","toolName":"read"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":"second"}}""",
        )

        val tools = state.tools()
        assertEquals(2, tools.size)
        assertEquals("first", tools[0].argumentsJson)
        assertEquals("call_first", tools[0].key)
        assertEquals("second", tools[1].argumentsJson)
        assertEquals("call_second", tools[1].key)
    }

    /**
     * A turn's structure, which is what the chat page folds on.
     *
     * The event order is the one captured from a real tool-using turn: a user
     * message, then six `turn_start`/`turn_end` pairs of which five end in a tool
     * call and the last produces the answer, then `agent_settled`.
     */
    @Test
    fun `records a turn's reply and its elapsed time`() {
        var clock = 1_000L
        fun tick(step: Long = 10L): Long = clock.also { clock += step }

        var state = ConversationState()
        fun apply(line: String) {
            state = ConversationReducer.reduce(state, PiRecordParser.parse(line), tick())
        }

        apply("""{"type":"agent_start"}""")
        apply("""{"type":"message_start","message":{"role":"user","content":[{"type":"text","text":"do it"}]}}""")
        apply("""{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""")
        apply("""{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_1","toolName":"bash"}}""")
        apply("""{"type":"message_end","message":{"role":"assistant","content":[{"type":"toolCall","id":"call_1","name":"bash"}],"stopReason":"toolUse"}}""")
        apply("""{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""")
        apply("""{"type":"message_update","assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":"done"}}""")
        apply("""{"type":"message_end","message":{"role":"assistant","content":[{"type":"text","text":"done"}],"stopReason":"stop"}}""")
        apply("""{"type":"agent_settled"}""")

        val turn = state.turns.single()
        assertTrue("the turn must be closed by agent_settled", turn.isComplete)
        assertEquals("the prompt that opened it", state.users().single().key, turn.promptKey)
        assertEquals("the reply that answered it", state.assistants().last().key, turn.finalReplyKey)
        assertTrue("elapsed time must be positive", turn.elapsed(clock) > 0)

        // The tool-only assistant message is not the turn's reply, and the rows a
        // finished turn hides are everything except the prompt and the answer.
        val hidden = state.foldedKeys()
        assertTrue("the tool card is folded away", state.tools().single().key in hidden)
        assertFalse("the reply stays visible", turn.finalReplyKey in hidden)
        assertFalse("the prompt stays visible", turn.promptKey in hidden)
        val noticed = ConversationReducer.notice(state, "retry")
        assertFalse("a notice is never folded", noticed.items.last().key in noticed.foldedKeys())
    }

    /**
     * pi reports a message's usage cumulatively as it streams, then repeats it on
     * `message_end`. Counting each report would multiply the tokens by the number
     * of streamed chunks.
     */
    @Test
    fun `counts a streamed message's usage once, not once per chunk`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","usage":{"input":10,"output":1,"totalTokens":11},"assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":"a"}}""",
            """{"type":"message_update","usage":{"input":10,"output":2,"totalTokens":12},"assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":"b"}}""",
            """{"type":"message_update","usage":{"input":10,"output":3,"totalTokens":13},"assistantMessageEvent":{"type":"text_end","contentIndex":0,"content":"ab"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[{"type":"text","text":"ab"}],"stopReason":"stop","usage":{"input":10,"output":3,"totalTokens":13}}}""",
        )

        assertEquals("13, not 11+12+13", 13L, state.usage.total.total)
        assertEquals(UsageInfo.EMPTY, state.usage.message)
    }

    // ------------------------------------------------------- interrupted calls

    /**
     * A provider stream cut mid-arguments (undici's `TypeError: terminated`) ends
     * the assistant message with `stopReason: "error"` and the tool call half
     * streamed. pi's loop `continue`s past an error or abort without executing
     * anything, so no `tool_execution_*` record ever names the card — which left
     * it on the live indicator for the rest of the turn, a spinner over a call
     * that never ran, while the retried turn answered underneath it.
     */
    @Test
    fun `a message that ended in error closes the tool calls it never executed`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_1","toolName":"bash"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_delta","contentIndex":1,"delta":"{\"command\": \"strin"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[],"stopReason":"error","errorMessage":"terminated"}}""",
        )

        val tool = state.tools().single()
        assertEquals(ToolState.Failed, tool.state)
        assertEquals("what streamed before the cut is kept", """{"command": "strin""", tool.argumentsJson)
    }

    /** The abort path has the same shape as the error one. */
    @Test
    fun `a message that ended aborted closes its streamed tool calls too`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_1","toolName":"bash"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[],"stopReason":"aborted"}}""",
        )

        assertEquals(ToolState.Failed, state.tools().single().state)
    }

    /**
     * The other side of the same rule: a call whose message ended `toolUse` is
     * still going to run, so ending the message must not fail it.
     */
    @Test
    fun `a message that ended toolUse leaves its calls to the execution events`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_1","toolName":"bash"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[{"type":"toolCall","id":"call_1","name":"bash"}],"stopReason":"toolUse"}}""",
            """{"type":"tool_execution_start","toolCallId":"call_1","toolName":"bash","args":{"command":"ls"}}""",
            """{"type":"tool_execution_end","toolCallId":"call_1","toolName":"bash","result":{"content":[{"type":"text","text":"a.txt"}]},"isError":false}""",
        )

        assertEquals("the call ran and reported, so it succeeded", ToolState.Succeeded, state.tools().single().state)
    }

    /**
     * Idle means nothing is running any more, so a call the events left behind —
     * started and never reported, or streamed and never executed — is finished
     * as a failure when the turn settles.
     */
    @Test
    fun `agent_settled finishes a call that never reported its end`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"user","content":[{"type":"text","text":"do it"}]}}""",
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_1","toolName":"bash"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[{"type":"toolCall","id":"call_1","name":"bash"}],"stopReason":"toolUse"}}""",
            """{"type":"tool_execution_start","toolCallId":"call_1","toolName":"bash","args":{"command":"ls"}}""",
            // No `tool_execution_end` — the process died running it.
            """{"type":"agent_settled"}""",
        )

        assertEquals(ToolState.Failed, state.tools().single().state)
        assertTrue("the turn is closed with the rest of the settle", state.turns.single().isComplete)
    }

    /**
     * The session layer's answer to a dead process: no `agent_settled` is coming,
     * so everything the turn left open is closed by hand.
     */
    @Test
    fun `an interrupted turn fails its unfinished call and closes`() {
        var state = fold(
            """{"type":"agent_start"}""",
            """{"type":"message_start","message":{"role":"user","content":[{"type":"text","text":"do it"}]}}""",
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"toolcall_start","contentIndex":1,"id":"call_1","toolName":"bash"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[{"type":"toolCall","id":"call_1","name":"bash"}],"stopReason":"toolUse"}}""",
            """{"type":"tool_execution_start","toolCallId":"call_1","toolName":"bash","args":{"command":"ls"}}""",
        )
        assertTrue(state.isStreaming)

        state = ConversationReducer.finalizeInterruptedTurn(state, now = 5_000L)

        assertEquals(ToolState.Failed, state.tools().single().state)
        assertTrue(state.turns.single().isComplete)
        assertFalse(state.isStreaming)
        assertNull(state.statusMessage)
    }

    /**
     * History has no `tool_execution_*` records — a rebuilt call learns its state
     * from the `toolResult` message behind it, and one with none never came back.
     * Restoring it as live drew a spinner for work that had stopped with the
     * process that was running it.
     */
    @Test
    fun `a restored call with no result behind it is a failure`() {
        val history = kotlinx.serialization.json.Json.parseToJsonElement(
            """
            {"messages":[
              {"role":"user","content":[{"type":"text","text":"check libc++"}],"timestamp":1000},
              {"role":"assistant","content":[{"type":"toolCall","id":"call_1","name":"bash",
                "arguments":{"command":"ls"}}],"stopReason":"error","errorMessage":"terminated",
                "timestamp":2000}
            ]}
            """.trimIndent(),
        )

        val state = ConversationReducer.replaceWithMessages(ConversationState(), history)

        assertEquals(ToolState.Failed, state.tools().single().state)
    }

    /**
     * The reader's Stop is a partial answer they asked to keep, not a failure. pi
     * reports it as `stopReason: "aborted"`; the original reducer turned that into
     * `error = "Aborted"` and drew it in the error ink under the answer.
     */
    @Test
    fun `a stop is a stopped answer, not an error`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"user","content":[{"type":"text","text":"write it"}]}}""",
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":"half"}}""",
            """{"type":"message_end","message":{"role":"assistant","content":[{"type":"text","text":"half"}],"stopReason":"aborted","errorMessage":"Aborted"}}""",
        )

        val answer = state.assistants().single()
        assertEquals(ReplyStatus.Stopped, answer.status)
        assertNull("a stop carries no error", answer.error)
        assertFalse(answer.isStreaming)
        assertEquals("aborted", answer.stopReason)
    }

    /** A process that went away leaves the last answer streaming; idle closes it. */
    @Test
    fun `a settled turn closes an answer whose end never arrived`() {
        val state = fold(
            """{"type":"message_start","message":{"role":"assistant","content":[],"stopReason":"pending"}}""",
            """{"type":"message_update","assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":"partial"}}""",
            """{"type":"agent_settled"}""",
        )

        val answer = state.assistants().single()
        assertEquals(ReplyStatus.Stopped, answer.status)
        assertFalse(answer.isStreaming)
    }

    /** The same answer read back from pi's file keeps its stopped state. */
    @Test
    fun `a restored aborted answer is stopped`() {
        val history = kotlinx.serialization.json.Json.parseToJsonElement(
            """
            {"messages":[
              {"role":"user","content":[{"type":"text","text":"write it"}],"timestamp":1000},
              {"role":"assistant","content":[{"type":"text","text":"half"}],
                "stopReason":"aborted","errorMessage":"Aborted","timestamp":2000}
            ]}
            """.trimIndent(),
        )

        val state = ConversationReducer.replaceWithMessages(ConversationState(), history)

        val answer = state.assistants().single()
        assertEquals(ReplyStatus.Stopped, answer.status)
        assertNull(answer.error)
    }
}

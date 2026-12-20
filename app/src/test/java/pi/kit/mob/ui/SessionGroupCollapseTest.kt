package pi.kit.mob.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pi.kit.mob.data.AgentMode
import pi.kit.mob.data.Workspace
import pi.kit.mob.locales.ChineseStrings
import pi.kit.mob.locales.EnglishStrings
import pi.kit.mob.locales.JapaneseStrings
import pi.kit.mob.pi.PiAgentSession.SessionSummary

/**
 * Which history groups the drawer has folded shut.
 *
 * The state is the whole of the fold's memory, so what it must guarantee is cheap to
 * state and easy to break: a fresh state is fully open, a toggle changes one group and
 * only that group, and the key is the group's identity rather than its position — a
 * rescan reorders the sections and a search narrows their rows, and a fold must stay on
 * the heading the reader touched. Then Select-all: it speaks for what the list draws,
 * which after a fold is no longer every filtered row.
 */
class SessionGroupCollapseTest {

    private fun summary(
        path: String,
        pinned: Boolean = false,
        modifiedAt: Long = 0,
        workspace: String? = null,
    ) = SessionSummary(
        path = path,
        title = path,
        hasExplicitName = false,
        messageCount = 1,
        modifiedAt = modifiedAt,
        pinned = pinned,
        workspace = workspace,
    )

    private fun group(key: String, paths: List<String>) =
        SessionGroup(key = key, label = key, sessions = paths.map { summary(it) })

    @Test
    fun `a fresh state has every group open`() {
        val state = SessionGroupCollapseState()
        assertTrue(state.collapsedKeys.isEmpty())
        assertFalse(state.isCollapsed(PINNED_GROUP_COLLAPSE_KEY))
        assertTrue(state.isExpanded(PINNED_GROUP_COLLAPSE_KEY))
    }

    @Test
    fun `toggling one group leaves the others open`() {
        val state = SessionGroupCollapseState()
        val key = "workspace:/home/app"

        assertTrue(state.toggle(key))
        assertTrue(state.isCollapsed(key))
        assertEquals(setOf(key), state.collapsedKeys)
        assertFalse(state.isCollapsed("workspace:/home/other"))

        assertFalse(state.toggle(key))
        assertFalse(state.isCollapsed(key))
        assertTrue(state.collapsedKeys.isEmpty())
    }

    @Test
    fun `collapse and expand are idempotent and setCollapsed agrees with them`() {
        val state = SessionGroupCollapseState()
        val key = "chat:chat-today"

        state.collapse(key)
        state.collapse(key)
        assertEquals(setOf(key), state.collapsedKeys)

        state.expand(key)
        state.expand(key)
        assertTrue(state.collapsedKeys.isEmpty())

        state.setCollapsed(key, true)
        assertTrue(state.isCollapsed(key))
        state.setCollapsed(key, false)
        assertFalse(state.isCollapsed(key))
    }

    @Test
    fun `the constructor keeps its own copy of the seed`() {
        val seed = mutableSetOf("pinned")
        val state = SessionGroupCollapseState(seed)
        seed += "chat:chat-today"

        assertEquals(setOf("pinned"), state.collapsedKeys)
    }

    @Test
    fun `expandAll opens every group`() {
        val state = SessionGroupCollapseState(setOf("pinned", "workspace:/a", "chat:chat-today"))
        state.expandAll()
        assertTrue(state.collapsedKeys.isEmpty())
    }

    @Test
    fun `a group key is namespaced by its mode and the pinned shelf has its own key`() {
        val group = group(key = "chat-today", paths = listOf("/tmp/a.jsonl"))

        assertEquals("workspace:chat-today", group.collapseKey(AgentMode.WORK))
        assertEquals("chat:chat-today", group.collapseKey(AgentMode.CHAT))
        assertNotEquals(group.collapseKey(AgentMode.WORK), group.collapseKey(AgentMode.CHAT))
        assertNotEquals(PINNED_GROUP_COLLAPSE_KEY, group.collapseKey(AgentMode.WORK))
        assertNotEquals(PINNED_GROUP_COLLAPSE_KEY, group.collapseKey(AgentMode.CHAT))
    }

    @Test
    fun `a fold follows the group's identity, not its position in the list`() {
        val home = "/data/data/pi.kit.mob/files/home"
        val added = "$home/projects/app"
        val workspaces = listOf(
            Workspace(path = "$home/workspace", label = "workspace", builtIn = true),
            Workspace(path = added, label = "app"),
        )
        fun grouped(sessions: List<SessionSummary>) = sessionGroups(
            sessions = sessions,
            workspaces = workspaces,
            defaultPath = "$home/workspace",
            unknownLabel = "unknown",
            chip = { name, _ -> name },
        )

        val first = grouped(
            listOf(
                summary("$home/a.jsonl", modifiedAt = 10, workspace = added),
                summary("$home/b.jsonl", modifiedAt = 20, workspace = "$home/workspace"),
            ),
        )
        assertEquals(listOf("workspace", "app"), first.map { it.label })

        val state = SessionGroupCollapseState()
        state.collapse(first.first { it.label == "app" }.collapseKey(AgentMode.WORK))

        // A later scan: a new conversation in `workspace` takes the first position, so
        // `app` is no longer index 0. Its fold must still be its own.
        val second = grouped(
            listOf(
                summary("$home/a.jsonl", modifiedAt = 10, workspace = added),
                summary("$home/b.jsonl", modifiedAt = 30, workspace = "$home/workspace"),
            ),
        )
        assertEquals(listOf("workspace", "app"), second.map { it.label })
        assertFalse(state.isCollapsed(second[0].collapseKey(AgentMode.WORK)))
        assertTrue(state.isCollapsed(second[1].collapseKey(AgentMode.WORK)))
    }

    @Test
    fun `select-all covers the expanded rows only`() {
        val pinned = listOf(summary("/pinned.jsonl", pinned = true))
        val app = group("workspace:/app", listOf("/app/1.jsonl", "/app/2.jsonl"))
        val work = group("workspace:/work", listOf("/work/1.jsonl"))
        val state = SessionGroupCollapseState()

        assertEquals(
            setOf("/pinned.jsonl", "/app/1.jsonl", "/app/2.jsonl", "/work/1.jsonl"),
            selectableSessionPaths(pinned, listOf(app, work), AgentMode.WORK, state.collapsedKeys),
        )

        state.collapse(app.collapseKey(AgentMode.WORK))
        assertEquals(
            setOf("/pinned.jsonl", "/work/1.jsonl"),
            selectableSessionPaths(pinned, listOf(app, work), AgentMode.WORK, state.collapsedKeys),
        )

        state.collapse(PINNED_GROUP_COLLAPSE_KEY)
        assertEquals(
            setOf("/work/1.jsonl"),
            selectableSessionPaths(pinned, listOf(app, work), AgentMode.WORK, state.collapsedKeys),
        )

        state.expand(app.collapseKey(AgentMode.WORK))
        assertEquals(
            setOf("/app/1.jsonl", "/app/2.jsonl", "/work/1.jsonl"),
            selectableSessionPaths(pinned, listOf(app, work), AgentMode.WORK, state.collapsedKeys),
        )
    }

    @Test
    fun `every mutator reports the resulting set once`() {
        val changes = mutableListOf<Set<String>>()
        val state = SessionGroupCollapseState(onChanged = { changes += it })

        state.collapse("pinned")
        state.toggle("workspace:/a")
        state.expand("pinned")
        state.setCollapsed("chat:today", true)
        state.expandAll()

        assertEquals(
            listOf(
                setOf("pinned"),
                setOf("pinned", "workspace:/a"),
                setOf("workspace:/a"),
                setOf("workspace:/a", "chat:today"),
                emptySet(),
            ),
            changes,
        )
    }

    @Test
    fun `a no-op mutation does not report a change`() {
        val changes = mutableListOf<Set<String>>()
        val state = SessionGroupCollapseState(setOf("pinned"), onChanged = { changes += it })

        state.collapse("pinned")
        state.expand("workspace:/a")
        state.setCollapsed("pinned", true)
        assertTrue(changes.isEmpty())

        state.expandAll()
        state.expandAll()
        assertEquals(listOf(emptySet<String>()), changes)
    }

    @Test
    fun `replaceAll adopts a restored set without writing it back`() {
        val changes = mutableListOf<Set<String>>()
        val state = SessionGroupCollapseState(setOf("pinned"), onChanged = { changes += it })

        state.replaceAll(setOf("workspace:/restored"))
        state.replaceAll(setOf("workspace:/restored"))

        assertEquals(setOf("workspace:/restored"), state.collapsedKeys)
        assertTrue("a store reload is not a user change", changes.isEmpty())
    }

    @Test
    fun `a state seeded from the store starts with those groups folded`() {
        val state = SessionGroupCollapseState(setOf(PINNED_GROUP_COLLAPSE_KEY, "workspace:/app"))

        assertTrue(state.isCollapsed(PINNED_GROUP_COLLAPSE_KEY))
        assertTrue(state.isCollapsed("workspace:/app"))
        assertFalse(state.isCollapsed("chat:chat-today"))
    }

    @Test
    fun `the saver round-trips the folded keys`() {
        val state = SessionGroupCollapseState(setOf(PINNED_GROUP_COLLAPSE_KEY, "workspace:/app"))
        val scope = SaverScope { true }
        val saved = with(SessionGroupCollapseState.Saver) { scope.save(state) }
        val restored = SessionGroupCollapseState.Saver.restore(saved!!)

        assertEquals(state.collapsedKeys, restored?.collapsedKeys)
    }

    @Test
    fun `the fold labels exist in all three catalogs`() {
        val catalogs = listOf(EnglishStrings, ChineseStrings, JapaneseStrings)
        val labels = catalogs.map { it.sessions.collapseGroup("app") to it.sessions.expandGroup("app") }
        assertTrue(labels.all { it.first.isNotBlank() && it.second.isNotBlank() })
        assertEquals(3, labels.toSet().size)
        assertTrue(catalogs.all { it.sessions.groupExpanded.isNotBlank() })
        assertTrue(catalogs.all { it.sessions.groupCollapsed.isNotBlank() })
        assertEquals("Collapse app", EnglishStrings.sessions.collapseGroup("app"))
        assertEquals("Expand app", EnglishStrings.sessions.expandGroup("app"))
    }
}

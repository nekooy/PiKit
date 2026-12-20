package pi.kit.mob.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import pi.kit.mob.data.AgentMode
import pi.kit.mob.pi.PiAgentSession

/**
 * Which history groups the drawer has folded shut.
 *
 * A group heading is a disclosure: a tap hides the rows under the heading and the next
 * heading takes their place; another tap brings them back. The state is keyed by the
 * group's stable identity — [PINNED_GROUP_COLLAPSE_KEY] for the pinned shelf, and
 * [collapseKey] for a workspace or time section — not by its position in the list: a
 * rescan, a search that narrows a group, or a conversation added to another group must
 * not move a fold to a heading the reader did not touch.
 *
 * It is a plain Compose state object rather than a `remember`ed set inside
 * `ConversationList` so `SessionsScreen` can take it as a parameter. The screen's
 * default is one remembered for the screen's own life, which already outlives a
 * drawer close: the panel stays composed once warmed
 * ([ConversationDrawerState.reachable]). A caller that hoists it above `key(session)`
 * — beside the drawer's scroll position — also keeps the folds across a conversation
 * switch.
 *
 * The root does that and feeds the object from
 * [pi.kit.mob.data.SessionGroupCollapseStore]: the initial set is the one on disk, and
 * [onChanged] writes every change back so a fold survives reopening the app and an
 * update. [replaceAll] is the reverse direction for a restore, and deliberately does not
 * call [onChanged]. [Saver] still lets any other owner survive a saved-state restore.
 */
@Stable
class SessionGroupCollapseState(
    initiallyCollapsed: Set<String> = emptySet(),
    private val onChanged: ((Set<String>) -> Unit)? = null,
) {

    /**
     * The folded group keys, as an immutable snapshot.
     *
     * This is a Compose snapshot state: reading it in composition subscribes to a
     * change, and every mutation publishes a new set rather than editing the old one.
     */
    var collapsedKeys: Set<String> by mutableStateOf(initiallyCollapsed.toSet())
        private set

    fun isCollapsed(key: String): Boolean = key in collapsedKeys

    fun isExpanded(key: String): Boolean = key !in collapsedKeys

    /** Folds or unfolds [key]; returns whether the group is collapsed afterwards. */
    fun toggle(key: String): Boolean {
        val nowCollapsed = key !in collapsedKeys
        publish(if (nowCollapsed) collapsedKeys + key else collapsedKeys - key)
        return nowCollapsed
    }

    /** Folds [key] shut; a no-op when it already is. */
    fun collapse(key: String) {
        if (key !in collapsedKeys) publish(collapsedKeys + key)
    }

    /** Opens [key]; a no-op when it already is. */
    fun expand(key: String) {
        if (key in collapsedKeys) publish(collapsedKeys - key)
    }

    fun setCollapsed(key: String, collapsed: Boolean) {
        if (collapsed) collapse(key) else expand(key)
    }

    /** Opens every group — the stored set becomes explicitly empty. */
    fun expandAll() {
        publish(emptySet())
    }

    /**
     * Replaces the snapshot from the store without writing it back.
     *
     * The reload after a restore sets the whole set at once; calling [onChanged] here
     * would write the restored value straight back into the preference file the restore
     * had just applied, and a same-value mutation is not a user change.
     */
    fun replaceAll(keys: Set<String>) {
        val next = keys.toSet()
        if (next != collapsedKeys) collapsedKeys = next
    }

    private fun publish(next: Set<String>) {
        if (next == collapsedKeys) return
        collapsedKeys = next
        onChanged?.invoke(next)
    }

    companion object {
        /**
         * Saves the folded keys for `rememberSaveable`.
         *
         * A caller that holds the state in `rememberSaveable` can use
         * `rememberSaveable(saver = SessionGroupCollapseState.Saver) { SessionGroupCollapseState() }`.
         * `RootContent` does not: it reads the persisted `SessionGroupCollapseStore` as the
         * source of truth so a fold survives a fresh launch, not only a saved-instance-state
         * restore. The default in [SessionsScreen] needs no saver because its life is the
         * screen's own composition.
         */
        val Saver: Saver<SessionGroupCollapseState, Any> = listSaver(
            save = { it.collapsedKeys.toList() },
            restore = { SessionGroupCollapseState(it.toSet()) },
        )
    }
}

/**
 * The collapse key of the pinned shelf — the one group heading that is not a
 * [SessionGroup].
 *
 * A constant rather than a derived name so the shelf has one identity in both modes:
 * "Pinned" is the same list of pinned conversations whichever side is on screen, so
 * folding it once folds it for both.
 */
internal const val PINNED_GROUP_COLLAPSE_KEY = "pinned"

/**
 * The collapse key of one [SessionGroup] in [mode].
 *
 * Namespaced by the mode because a key has to be unique in the list that is on
 * screen, while the state may be hoisted above a conversation switch between modes: a
 * work group whose path happens to read like a chat bucket must not inherit the chat
 * heading's fold.
 */
internal fun SessionGroup.collapseKey(mode: AgentMode): String = when (mode) {
    AgentMode.WORK -> "workspace:$key"
    AgentMode.CHAT -> "chat:$key"
}

/**
 * The rows Select-all may tick: every row the list is drawing right now.
 *
 * A folded group is still part of the history — its heading carries the count of the
 * rows it holds — but its rows are not on screen, and a select-all that ticked them
 * would put a check on conversations the reader cannot see (the delete question names
 * them all, but the surprise has already happened). So a folded group's rows are left
 * out. A row that was selected before its group was folded stays selected and is
 * counted in the header: a fold is a view, not a deselection.
 */
internal fun selectableSessionPaths(
    pinned: List<PiAgentSession.SessionSummary>,
    groups: List<SessionGroup>,
    mode: AgentMode,
    collapsed: Set<String>,
): Set<String> = buildSet {
    if (PINNED_GROUP_COLLAPSE_KEY !in collapsed) {
        pinned.forEach { add(it.path) }
    }
    groups.forEach { group ->
        if (group.collapseKey(mode) !in collapsed) addAll(group.sessions.map { it.path })
    }
}
